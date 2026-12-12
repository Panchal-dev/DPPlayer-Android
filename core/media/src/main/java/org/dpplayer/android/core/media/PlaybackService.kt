@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import org.dpplayer.android.core.media.chapters.ChapterExtractor
import org.dpplayer.android.core.media.engine.OffsetSubtitleParserFactory
import org.dpplayer.android.core.model.ChapterMarker
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import org.dpplayer.android.core.data.logging.AppErrorLogger
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.media.audio.AudioFxController
import org.dpplayer.android.core.media.engine.DPRenderersFactory
import org.dpplayer.android.core.media.engine.DecoderModeMapper
import org.dpplayer.android.core.media.engine.StereoModeProcessor
import org.dpplayer.android.core.media.tracks.TrackSelectorHelper
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.AudioFxConfig
import org.dpplayer.android.core.model.DecoderModeOption
import org.dpplayer.android.core.model.LoopMode
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.MediaProperties
import org.dpplayer.android.core.model.StereoMode
import org.dpplayer.android.core.model.TrackInfo
import org.dpplayer.android.core.model.YouTubeStreamOption
import org.dpplayer.android.core.model.YouTubeVideoInfo
import org.dpplayer.android.core.network.NetworkBrowserRepository
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import org.koin.android.ext.android.inject
import kotlin.math.roundToInt

/**
 * Foreground MediaSessionService owning ExoPlayer, nextlib FFmpeg DecoderManager,
 * AudioFxController, automatic HW+ fallback, and live DataStore settings synchronization.
 */
class PlaybackService : MediaSessionService() {

    private val settingsRepo: SettingsRepository by inject()
    private val playbackRepo: PlaybackDataRepository by inject()
    private val networkRepo: NetworkBrowserRepository by inject()
    private val bridge: PlaybackBridge by inject()

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stereoProcessor = StereoModeProcessor()
    private lateinit var audioFx: AudioFxController
    private lateinit var player: ExoPlayer
    private lateinit var decoderManager: DecoderManager
    private var mediaSession: MediaSession? = null

    @Volatile
    private var audioOffsetMs: Long = 0L

    private var latestSettings: AppSettings = AppSettings()
    private var currentFolderId: String? = null
    private var currentQueueMeta: Map<String, MediaItemModel> = emptyMap()
    private var currentIsNetwork: Boolean = false
    private var restoredForUri: String? = null
    private var fallbackTriedForUri: String? = null
    private var audioFallbackStep = 0
    private var videoFallbackStep = 0
    private var warnedNoAudioForUri: String? = null
    private var lastSavedAtMs: Long = 0L
    private var muted: Boolean = false
    private var positionTickerJob: Job? = null
    private var chapterLoadJob: Job? = null
    private var subSyncRefreshJob: Job? = null
    private var currentChapters: List<ChapterMarker> = emptyList()

    private val diagListener = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            if (latestSettings.debugLogsEnabled) Log.i(TAG, "video decoder: $decoderName")
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            if (latestSettings.debugLogsEnabled) Log.i(TAG, "audio decoder: $decoderName")
        }

        override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
            Log.w(TAG, "player error: ${error.errorCodeName} ${error.message}")
            AppErrorLogger.logError("Playback", "${error.errorCodeName}: ${error.message}", error)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            audioFx.attachSession(audioSessionId)
        }

        override fun onRenderedFirstFrame() {
            if (prepareStarted != 0L) {
                Log.d(TAG, "Queue to first frame: ${android.os.SystemClock.elapsedRealtime() - prepareStarted} ms")
                prepareStarted = 0L
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncStateSnapshot()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                saveCurrentPositionNow(forceFinished = true)
            }
            syncStateSnapshot()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // onMediaItemTransition already exposes the *new* item's clock and title.
            val old = oldPosition.mediaItem ?: return
            if (newPosition.mediaItem == null || old.mediaId == newPosition.mediaItem?.mediaId) return
            val previous = bridge.engineState.value
            if (previous.currentUri == old.mediaId) {
                savePositionForUri(old.mediaId, oldPosition.positionMs, previous.durationMs, previous)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val nextUri = mediaItem?.mediaId
            restoredForUri = null
            if (fallbackTriedForUri != null && fallbackTriedForUri != nextUri) {
                fallbackTriedForUri = null
                audioFallbackStep = 0
                videoFallbackStep = 0
                val opt = if (currentIsNetwork) latestSettings.networkDecoder else latestSettings.localDecoder
                decoderManager.selectVideoDecoder(DecoderModeMapper.toNextlib(opt))
                decoderManager.selectAudioDecoder(DecoderMode.AUTO)
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .build()
            }
            if (nextUri != null && reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                serviceScope.launch {
                    if (latestSettings.resumePlayback) {
                        val saved = playbackRepo.getResumePosition(nextUri)
                        if (saved > 3_000L && player.currentMediaItem?.mediaId == nextUri) {
                            player.seekTo(saved)
                        }
                    }
                }
            }
            loadChaptersForUri(nextUri)
            syncStateSnapshot()
        }

        override fun onMetadata(metadata: Metadata) {
            val id3Chapters = ArrayList<ChapterMarker>()
            for (i in 0 until metadata.length()) {
                val entry = metadata.get(i) as? ChapterFrame ?: continue
                var title = ""
                for (s in 0 until entry.subFrameCount) {
                    val tf = entry.getSubFrame(s) as? TextInformationFrame
                    if (tf != null && tf.id == "TIT2" && tf.values.isNotEmpty()) {
                        title = tf.values.first()
                        break
                    }
                }
                id3Chapters += ChapterMarker(
                    title = title.ifBlank { "Chapter ${id3Chapters.size + 1}" },
                    startMs = entry.startTimeMs.toLong().coerceAtLeast(0L),
                    endMs = entry.endTimeMs.toLong().coerceAtLeast(0L),
                )
            }
            if (id3Chapters.isNotEmpty() && currentChapters.isEmpty()) {
                currentChapters = id3Chapters.sortedBy { it.startMs }
                bridge.publishState { it.copy(chapters = currentChapters) }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            restorePerFileStateIfNeeded()
            val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            val audioOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)
            val id = player.currentMediaItem?.mediaId
            if (audioGroups.isNotEmpty() && audioGroups.none { it.isSelected } && !audioOff && id != null && warnedNoAudioForUri != id) {
                warnedNoAudioForUri = id
                bridge.emitEvent(PlaybackServiceEvent.Toast("Audio codec not supported on this device"))
            }
            syncStateSnapshot()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) = syncStateSnapshot()
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = syncStateSnapshot()
        override fun onRepeatModeChanged(repeatMode: Int) = syncStateSnapshot()
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = syncStateSnapshot()
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = syncStateSnapshot()

        override fun onPlayerError(error: PlaybackException) {
            if (!tryAutomaticDecoderFallback(error)) {
                bridge.emitEvent(PlaybackServiceEvent.Error("Playback error: ${error.errorCodeName}"))
            }
        }
    }

    private val screenOffReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF && settingsRepo.settingsFlow.value.pauseOnScreenOff) {
                player.pause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioFx = AudioFxController(this, playbackRepo)
        player = buildExoPlayer(latestSettings)
        androidx.core.content.ContextCompat.registerReceiver(
            this, screenOffReceiver, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        val launchIntent = Intent()
            .setClassName(packageName, "org.dpplayer.android.PlayerHostActivity")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .build()

        audioFx.attachSession(player.audioSessionId)
        bridge.attachService(this, player)
        observeSettingsLive()
        observeAudioFxState()
        startPositionTicker()
    }

    private fun buildExoPlayer(settings: AppSettings): ExoPlayer {
        val activeOpt = if (currentIsNetwork) settings.networkDecoder else settings.localDecoder
        val dm = DecoderManager(DecoderModeMapper.toNextlib(activeOpt), DecoderMode.AUTO)
        stereoProcessor.mode = settings.stereoMode
        val renderersFactory = DPRenderersFactory(
            context = this,
            swAudioFirst = settings.swAudioDecoderFirst,
            stereoProcessor = stereoProcessor,
            audioOffsetMs = { audioOffsetMs },
        ).setDecoderManager(dm)

        val targetBytes = if (currentIsNetwork) 32 * 1024 * 1024 else 24 * 1024 * 1024
        val maxBufferMs = if (currentIsNetwork) (settings.bufferSizeSec.coerceIn(15, 180) * 1000) else (settings.bufferSizeSec.coerceIn(15, 30) * 1000)
        val minBufferMs = if (currentIsNetwork) 10_000 else 5_000
        val playbackStartMs = if (currentIsNetwork) 800 else 150
        val rebufferResumeMs = if (currentIsNetwork) 1_500 else 300
        val backBufferMs = if (currentIsNetwork) 10_000 else 15_000
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minBufferMs, maxBufferMs, playbackStartMs, rebufferResumeMs)
            .setTargetBufferBytes(targetBytes)
            .setBackBuffer(backBufferMs, true)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        val subParserFactory = OffsetSubtitleParserFactory(
            offsetMsProvider = { latestSettings.subtitleSyncOffsetMs },
            speedPctProvider = { latestSettings.subtitleSpeedPercent },
        )
        val mediaSourceFactory = DefaultMediaSourceFactory(this, extractorsFactory)
            .setSubtitleParserFactory(subParserFactory)

        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .setWakeMode(if (settings.pauseOnScreenOff) C.WAKE_MODE_NONE else C.WAKE_MODE_LOCAL)
            .setHandleAudioBecomingNoisy(settings.pauseOnHeadphoneUnplug)
            .setSeekBackIncrementMs(settings.seekStepSec * 1000L)
            .setSeekForwardIncrementMs(settings.seekStepSec * 1000L)
            .build()

        // MX-style Fast Keyframe Seeking: decodes 1 I-frame (~25ms) instead of 250+ hidden frames!
        exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        exo.pauseAtEndOfMediaItems = !settings.autoPlayNext
        exo.trackSelectionParameters = TrackSelectorHelper.buildDefaultParameters(exo.trackSelectionParameters, settings)
        dm.attach(exo)
        exo.addAnalyticsListener(diagListener)
        exo.addListener(playerListener)
        decoderManager = dm
        return exo
    }

    private fun observeSettingsLive() {
        serviceScope.launch {
            var initialized = false
            settingsRepo.settingsFlow.collect { next ->
                val prev = latestSettings
                latestSettings = next
                if (!initialized) {
                    initialized = true
                    applyLiveSettings(prev, next, forceAll = true)
                } else {
                    applyLiveSettings(prev, next, forceAll = false)
                }
            }
        }
    }

    private fun observeAudioFxState() {
        serviceScope.launch {
            combine(
                audioFx.activeConfig,
                audioFx.bandFreqsHz,
                audioFx.maxBandDb,
            ) { cfg, freqs, maxDb -> Triple(cfg, freqs, maxDb) }
                .collect { (cfg, freqs, maxDb) ->
                    bridge.publishAudioFx(cfg, freqs, maxDb)
                }
        }
    }

    private fun applyLiveSettings(prev: AppSettings, next: AppSettings, forceAll: Boolean) {
        if (forceAll || prev.pauseOnScreenOff != next.pauseOnScreenOff) {
            player.setWakeMode(if (next.pauseOnScreenOff) C.WAKE_MODE_NONE else C.WAKE_MODE_LOCAL)
        }
        if (forceAll || prev.pauseOnHeadphoneUnplug != next.pauseOnHeadphoneUnplug) {
            player.setHandleAudioBecomingNoisy(next.pauseOnHeadphoneUnplug)
        }
        if (forceAll || prev.autoPlayNext != next.autoPlayNext) {
            player.pauseAtEndOfMediaItems = !next.autoPlayNext
        }
        if (forceAll || prev.stereoMode != next.stereoMode) {
            stereoProcessor.mode = next.stereoMode
        }
        if (forceAll || prev.volumeBoostMb != next.volumeBoostMb) {
            audioFx.applyVolumeBoost(next.volumeBoostMb)
        }
        if (forceAll || prev.pitchCorrectionOnSpeed != next.pitchCorrectionOnSpeed) {
            val sp = player.playbackParameters.speed
            player.playbackParameters = PlaybackParameters(sp, if (next.pitchCorrectionOnSpeed) 1f else sp)
        }
        if (!forceAll && (prev.localDecoder != next.localDecoder || prev.networkDecoder != next.networkDecoder)) {
            val desired = if (currentIsNetwork) next.networkDecoder else next.localDecoder
            decoderManager.selectVideoDecoder(DecoderModeMapper.toNextlib(desired))
            if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare()
            syncStateSnapshot()
        }
        if (!forceAll && (prev.subtitleSyncOffsetMs != next.subtitleSyncOffsetMs || prev.subtitleSpeedPercent != next.subtitleSpeedPercent)) {
            val hasActiveSubs = !player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) &&
                player.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
            if (hasActiveSubs && player.mediaItemCount > 0) {
                subSyncRefreshJob?.cancel()
                subSyncRefreshJob = serviceScope.launch {
                    delay(280L)
                    val idx = player.currentMediaItemIndex
                    val pos = player.currentPosition
                    val pwr = player.playWhenReady
                    val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                    player.setMediaItems(items, idx, pos)
                    player.prepare()
                    player.playWhenReady = pwr
                }
            }
        }
        if (!forceAll && (prev.swAudioDecoderFirst != next.swAudioDecoderFirst || prev.bufferSizeSec != next.bufferSizeSec)) {
            rebuildPlayerPreservingState()
        }
    }

    private fun rebuildPlayerPreservingState() {
        val old = player
        val items = (0 until old.mediaItemCount).map { old.getMediaItemAt(it) }
        val idx = old.currentMediaItemIndex.coerceAtLeast(0)
        val pos = old.currentPosition.coerceAtLeast(0L)
        val playWhenReady = old.playWhenReady
        val params = old.playbackParameters
        val repeat = old.repeatMode
        val shuffle = old.shuffleModeEnabled
        val trackParams = old.trackSelectionParameters
        val volume = old.volume

        val fresh = buildExoPlayer(latestSettings)
        if (items.isNotEmpty()) fresh.setMediaItems(items, idx, pos)
        fresh.playbackParameters = params
        fresh.repeatMode = repeat
        fresh.shuffleModeEnabled = shuffle
        fresh.trackSelectionParameters = trackParams
        fresh.volume = volume
        fresh.prepare()
        fresh.playWhenReady = playWhenReady

        mediaSession?.player = fresh
        player = fresh
        old.removeListener(playerListener)
        old.release()
        audioFx.attachSession(fresh.audioSessionId)
        bridge.updatePlayerInstance(fresh)
        syncStateSnapshot()
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = serviceScope.launch {
            while (isActive) {
                syncPositionOnly()
                val now = System.currentTimeMillis()
                if (player.isPlaying && now - lastSavedAtMs >= 5_000L) {
                    lastSavedAtMs = now
                    saveCurrentPositionNow()
                }
                delay(if (player.isPlaying) 300L else 800L)
            }
        }
    }

    /** Ultra-lightweight clock tick: updates ONLY progressState so PlayerScreen never recomposes while watching! */
    private fun syncPositionOnly() {
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: bridge.engineState.value.durationMs
        val pos = player.currentPosition.coerceAtLeast(0L)
        val buf = player.bufferedPosition.coerceAtLeast(0L)
        bridge.publishProgress(pos, buf, dur)
        val playing = player.isPlaying
        val buffering = player.playbackState == Player.STATE_BUFFERING
        val cur = bridge.engineState.value
        if (cur.isPlaying != playing || cur.isBuffering != buffering || (dur > 0L && cur.durationMs != dur)) {
            bridge.publishState {
                it.copy(
                    isPlaying = playing,
                    isBuffering = buffering,
                    durationMs = if (dur > 0L) dur else it.durationMs,
                )
            }
        }
    }

    // -------------------- Playback Entry Points --------------------

    private var queueJob: Job? = null
    private var prepareStarted = 0L

    fun playQueue(items: List<MediaItemModel>, startIndex: Int, folderId: String?, explicitResume: Boolean = false) {
        if (items.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, items.lastIndex)
        val target = items[safeIdx]

        // Explicit Play/Resume requests must wake paused sessions without rebuilding the queue.
        if (player.currentMediaItem?.mediaId == target.uri &&
            player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        ) {
            player.play()
            syncStateSnapshot()
            return
        }

        queueJob?.cancel()
        currentFolderId = folderId ?: target.folderId.ifBlank { null }
        currentIsNetwork = target.isNetwork
        currentQueueMeta = mapOf(target.uri to target)
        restoredForUri = null
        fallbackTriedForUri = null
        warnedNoAudioForUri = null

        val desiredDecoder = if (currentIsNetwork) latestSettings.networkDecoder else latestSettings.localDecoder
        decoderManager.selectVideoDecoder(DecoderModeMapper.toNextlib(desiredDecoder))

        prepareStarted = android.os.SystemClock.elapsedRealtime()
        queueJob = serviceScope.launch {
            val resume = async {
                if (explicitResume || latestSettings.resumePlayback) {
                    playbackRepo.getResumePosition(target.uri).coerceAtLeast(0L)
                } else 0L
            }
            fun toItem(m: MediaItemModel) = MediaItem.Builder()
                .setUri(Uri.parse(m.uri))
                .setMediaId(m.uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(m.displayTitle)
                        .setDisplayTitle(m.displayTitle)
                        .setArtist(m.artist)
                        .setMediaType(if (m.isAudio) MediaMetadata.MEDIA_TYPE_MUSIC else MediaMetadata.MEDIA_TYPE_VIDEO)
                        .build()
                ).build()

            // Start decoding the selected item before constructing the rest of a large folder.
            val first = toItem(target)
            player.setMediaItem(first, resume.await())
            player.prepare()
            player.play()
            if (items.size > 1) {
                val (metadata, queue) = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    items.associateBy { it.uri } to items.mapIndexed { index, item ->
                        if (index == safeIdx) first else toItem(item)
                    }
                }
                currentQueueMeta = metadata
                if (safeIdx < items.lastIndex) player.addMediaItems(queue.subList(safeIdx + 1, items.size))
                if (safeIdx > 0) player.addMediaItems(0, queue.subList(0, safeIdx))
            }
            syncStateSnapshot()
        }
    }

    fun playSingleUri(uri: Uri, title: String, isAudio: Boolean, isNetwork: Boolean) {
        val model = MediaItemModel(
            uri = uri.toString(),
            title = title,
            displayTitle = title,
            isAudio = isAudio,
            isNetwork = isNetwork,
        )
        playQueue(listOf(model), 0, null)
    }

    fun playYouTubeOption(info: YouTubeVideoInfo, option: YouTubeStreamOption) {
        queueJob?.cancel()
        currentFolderId = null
        currentIsNetwork = true
        currentQueueMeta = emptyMap()
        restoredForUri = null
        fallbackTriedForUri = null
        warnedNoAudioForUri = null

        decoderManager.selectVideoDecoder(DecoderModeMapper.toNextlib(latestSettings.networkDecoder))

        val id = info.canonicalUrl
        val metadata = MediaMetadata.Builder()
            .setTitle(info.title)
            .setDisplayTitle(info.title)
            .setArtist(info.author.ifBlank { null })
            .setMediaType(if (option.height == 0) MediaMetadata.MEDIA_TYPE_MUSIC else MediaMetadata.MEDIA_TYPE_VIDEO)
            .build()

        fun buildItem(streamUrl: String) = MediaItem.Builder()
            .setUri(streamUrl)
            .setMediaId(id)
            .setMediaMetadata(metadata)
            .build()

        val ua = networkRepo.userAgentForYouTube(option.videoUrl ?: option.audioUrl)
        val timeoutMs = latestSettings.networkTimeoutSec * 1000
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(timeoutMs)
            .setReadTimeoutMs(timeoutMs)
        val progFactory = ProgressiveMediaSource.Factory(httpFactory)

        val source = when {
            !option.hlsUrl.isNullOrBlank() ->
                HlsMediaSource.Factory(httpFactory).createMediaSource(buildItem(option.hlsUrl!!))
            !option.videoUrl.isNullOrBlank() && !option.audioUrl.isNullOrBlank() ->
                MergingMediaSource(
                    progFactory.createMediaSource(buildItem(option.videoUrl!!)),
                    progFactory.createMediaSource(MediaItem.fromUri(option.audioUrl!!)),
                )
            else ->
                progFactory.createMediaSource(buildItem(option.videoUrl ?: option.audioUrl ?: id))
        }

        serviceScope.launch {
            val startPos = if (latestSettings.resumePlayback && !info.isLive) {
                playbackRepo.getResumePosition(id).takeIf { it > 3_000L } ?: 0L
            } else {
                0L
            }
            playbackRepo.recordRecentStream(id, info.title)
            player.setMediaSource(source, startPos)
            player.prepare()
            player.play()
            syncStateSnapshot()
        }
    }

    // -------------------- Controls & Mutators --------------------

    fun togglePlayPause() {
        if (player.isPlaying) {
            pause()
            return
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
        syncStateSnapshot()
    }

    fun play() {
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
        syncStateSnapshot()
    }

    fun pause() {
        player.pause()
        saveCurrentPositionNow()
        syncStateSnapshot()
    }

    fun seekTo(positionMs: Long) {
        val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: bridge.engineState.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        // Lightweight clock update only -> zero full track/queue recomposition on +/-10s or scrub seeks
        bridge.publishProgress(clamped, player.bufferedPosition.coerceAtLeast(0L), dur)
    }

    fun seekBy(deltaMs: Long) = seekTo(player.currentPosition + deltaMs)

    fun skipNext() {
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
        syncStateSnapshot()
    }

    fun skipPrevious() {
        if (player.hasPreviousMediaItem() && player.currentPosition < 4_000L) {
            player.seekToPreviousMediaItem()
        } else {
            player.seekTo(0L)
        }
        syncStateSnapshot()
    }

    fun skipToQueueIndex(index: Int) {
        if (index in 0 until player.mediaItemCount) {
            player.seekTo(index, 0L)
            syncStateSnapshot()
        }
    }

    fun setSpeed(speed: Float, persistPerFile: Boolean = true) {
        val clamped = ((speed * 100f).roundToInt() / 100f).coerceIn(0.25f, 4.0f)
        val pitch = if (latestSettings.pitchCorrectionOnSpeed) 1.0f else clamped
        player.playbackParameters = PlaybackParameters(clamped, pitch)
        if (persistPerFile) {
            val uri = player.currentMediaItem?.mediaId
            if (uri != null) {
                serviceScope.launch(Dispatchers.IO) {
                    playbackRepo.updateFileState(uri) { it.copy(speed = clamped) }
                }
            }
        }
        syncStateSnapshot()
    }

    fun cycleLoopMode(): LoopMode {
        val next = currentLoopMode().nextCycle()
        player.repeatMode = when (next) {
            LoopMode.OFF -> Player.REPEAT_MODE_OFF
            LoopMode.ONE -> Player.REPEAT_MODE_ONE
            LoopMode.ALL -> Player.REPEAT_MODE_ALL
        }
        syncStateSnapshot()
        return next
    }

    fun toggleShuffle(): Boolean {
        val next = !player.shuffleModeEnabled
        player.shuffleModeEnabled = next
        syncStateSnapshot()
        return next
    }

    fun setMuted(isMuted: Boolean) {
        muted = isMuted
        player.volume = if (isMuted) 0f else 1f
        syncStateSnapshot()
    }

    fun setVideoDisplayEnabled(enabled: Boolean) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled)
            .build()
        syncStateSnapshot()
    }

    fun setDecoderMode(option: DecoderModeOption, isNetwork: Boolean) {
        serviceScope.launch {
            settingsRepo.update { s ->
                if (currentIsNetwork) s.copy(networkDecoder = option) else s.copy(localDecoder = option)
            }
        }
        fallbackTriedForUri = null
        decoderManager.selectVideoDecoder(DecoderModeMapper.toNextlib(option))
        if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare()
        syncStateSnapshot()
    }

    fun setAudioOffsetMs(offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-5_000L, 5_000L)
        audioOffsetMs = clamped
        val uri = player.currentMediaItem?.mediaId
        if (uri != null) {
            serviceScope.launch(Dispatchers.IO) {
                playbackRepo.updateFileState(uri) { it.copy(audioOffsetMs = clamped) }
            }
        }
        syncStateSnapshot()
    }

    fun setStereoMode(mode: StereoMode) {
        stereoProcessor.mode = mode
        serviceScope.launch {
            settingsRepo.update { it.copy(stereoMode = mode) }
        }
    }

    fun applyAudioFx(config: AudioFxConfig) {
        audioFx.applyAndSave(config)
    }

    fun selectAudioTrack(track: TrackInfo?) {
        TrackSelectorHelper.selectTrack(player, C.TRACK_TYPE_AUDIO, track)
        val uri = player.currentMediaItem?.mediaId ?: return
        val key = track?.key ?: "off"
        serviceScope.launch(Dispatchers.IO) {
            playbackRepo.updateFileState(uri) { it.copy(audioTrackKey = key) }
        }
        syncStateSnapshot()
    }

    fun selectSubtitleTrack(track: TrackInfo?) {
        TrackSelectorHelper.selectTrack(player, C.TRACK_TYPE_TEXT, track)
        val uri = player.currentMediaItem?.mediaId ?: return
        val key = track?.key ?: "off"
        serviceScope.launch(Dispatchers.IO) {
            playbackRepo.updateFileState(uri) { it.copy(subtitleTrackKey = key) }
        }
        syncStateSnapshot()
    }

    fun setSubtitleAuto() {
        TrackSelectorHelper.setTrackAuto(player, C.TRACK_TYPE_TEXT, enabled = true)
        val uri = player.currentMediaItem?.mediaId ?: return
        serviceScope.launch(Dispatchers.IO) {
            playbackRepo.updateFileState(uri) { it.copy(subtitleTrackKey = null) }
        }
        syncStateSnapshot()
    }

    fun addExternalSubtitle(subUri: Uri, label: String) {
        val idx = player.currentMediaItemIndex
        val cur = player.currentMediaItem ?: return
        val pos = player.currentPosition
        val playWhenReady = player.playWhenReady

        val subConfig = MediaItem.SubtitleConfiguration.Builder(subUri)
            .setMimeType(TrackSelectorHelper.subtitleMimeForFilename(label))
            .setLanguage("und")
            .setLabel(label)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()

        val existing = cur.localConfiguration?.subtitleConfigurations.orEmpty()
        val updated = cur.buildUpon().setSubtitleConfigurations(existing + subConfig).build()
        val items = (0 until player.mediaItemCount).map { if (it == idx) updated else player.getMediaItemAt(it) }
        player.setMediaItems(items, idx, pos)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        player.prepare()
        player.playWhenReady = playWhenReady
        bridge.emitEvent(PlaybackServiceEvent.Toast("Loaded subtitle: $label"))
    }

    fun addExternalAudio(audioUri: Uri, label: String) {
        val cur = player.currentMediaItem ?: return
        val pos = player.currentPosition
        val playWhenReady = player.playWhenReady
        val dsf = DefaultDataSource.Factory(this)
        val merged = MergingMediaSource(
            ProgressiveMediaSource.Factory(dsf).createMediaSource(cur),
            ProgressiveMediaSource.Factory(dsf).createMediaSource(MediaItem.fromUri(audioUri)),
        )
        player.setMediaSource(merged, pos)
        player.prepare()
        player.playWhenReady = playWhenReady
        bridge.emitEvent(PlaybackServiceEvent.Toast("External audio attached: $label"))
    }

    // -------------------- HW+ Automatic Decoder Fallback --------------------

    private fun tryAutomaticDecoderFallback(error: PlaybackException): Boolean {
        val isDecoderErr = error.errorCode in setOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        )
        val id = player.currentMediaItem?.mediaId ?: return false
        if (!isDecoderErr) return false
        if (fallbackTriedForUri != id) {
            fallbackTriedForUri = id
            audioFallbackStep = 0
            videoFallbackStep = 0
        }

        val fmt: Format? = (error as? ExoPlaybackException)?.rendererFormat
        val isAudio = fmt?.sampleMimeType?.startsWith("audio") == true ||
            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED

        val message: String
        val target: String
        if (isAudio) {
            when (audioFallbackStep++) {
                0 -> {
                    val usingFfmpeg = decoderManager.activeAudioMode == DecoderMode.FFMPEG || latestSettings.swAudioDecoderFirst
                    decoderManager.selectAudioDecoder(if (usingFfmpeg) DecoderMode.SOFTWARE else DecoderMode.FFMPEG)
                    target = "audio"
                    message = "Switched audio decoder automatically"
                }
                else -> {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .build()
                    target = "no_audio"
                    message = "Audio format unsupported â€” playing video without sound"
                }
            }
        } else {
            if (videoFallbackStep++ > 0 || decoderManager.videoMode == DecoderMode.FFMPEG) return false
            decoderManager.selectVideoDecoder(DecoderMode.FFMPEG)
            target = "video"
            message = "Switched to SW (FFmpeg) video decoder"
        }

        val pos = player.currentPosition.coerceAtLeast(0L)
        player.prepare()
        player.seekTo(pos)
        player.play()
        bridge.emitEvent(PlaybackServiceEvent.AutoFallback(target, message))
        syncStateSnapshot()
        return true
    }

    private fun restorePerFileStateIfNeeded() {
        val uri = player.currentMediaItem?.mediaId ?: return
        if (restoredForUri == uri || player.currentTracks.isEmpty) return
        restoredForUri = uri

        serviceScope.launch {
            val saved = playbackRepo.getFileState(uri)
            if (player.currentMediaItem?.mediaId != uri) return@launch

            if (saved.speed != player.playbackParameters.speed) {
                val pitch = if (latestSettings.pitchCorrectionOnSpeed) 1.0f else saved.speed
                player.playbackParameters = PlaybackParameters(saved.speed, pitch)
            }
            audioOffsetMs = saved.audioOffsetMs

            val audioTracks = TrackSelectorHelper.extractTracks(player.currentTracks, C.TRACK_TYPE_AUDIO)
            val subTracks = TrackSelectorHelper.extractTracks(player.currentTracks, C.TRACK_TYPE_TEXT)

            when (val ak = saved.audioTrackKey) {
                null, "" -> {}
                "off" -> TrackSelectorHelper.selectTrack(player, C.TRACK_TYPE_AUDIO, null)
                else -> audioTracks.firstOrNull { it.key == ak }?.let {
                    TrackSelectorHelper.selectTrack(player, C.TRACK_TYPE_AUDIO, it)
                }
            }
            when (val sk = saved.subtitleTrackKey) {
                null, "" -> {}
                "off" -> TrackSelectorHelper.selectTrack(player, C.TRACK_TYPE_TEXT, null)
                else -> subTracks.firstOrNull { it.key == sk }?.let {
                    TrackSelectorHelper.selectTrack(player, C.TRACK_TYPE_TEXT, it)
                }
            }
            syncStateSnapshot()
        }
    }

    fun saveCurrentPositionNow(forceFinished: Boolean = false) {
        val item = player.currentMediaItem ?: return
        val uri = item.mediaId.takeIf { it.isNotBlank() } ?: return
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val pos = if (forceFinished) dur else player.currentPosition
        savePositionForUri(uri, pos, dur)
    }

    private fun savePositionForUri(uri: String, posMs: Long, durMs: Long, previous: PlaybackEngineState? = null) {
        val meta = currentQueueMeta[uri]
        val folder = if (previous != null) previous.currentFolderId else currentFolderId
        val network = previous?.isNetworkStream ?: currentIsNetwork
        val title = previous?.currentTitle ?: player.currentMediaItem?.mediaMetadata?.title?.toString()
            ?: meta?.displayTitle
            ?: Uri.parse(uri).lastPathSegment
            ?: "Video"
        val isAudio = previous?.isMusic ?: bridge.engineState.value.isMusic
        if (posMs > 1_000L || durMs > 0L) {
            serviceScope.launch(Dispatchers.IO) {
                playbackRepo.saveHistoryProgress(
                    uri = uri,
                    title = title,
                    folderId = folder ?: meta?.folderId?.ifBlank { null },
                    durationMs = durMs,
                    positionMs = posMs,
                    sizeBytes = meta?.sizeBytes ?: 0L,
                    isAudio = isAudio,
                    isNetwork = network,
                )
            }
        }
    }

    private fun loadChaptersForUri(uri: String?) {
        chapterLoadJob?.cancel()
        currentChapters = emptyList()
        bridge.publishState { it.copy(chapters = emptyList()) }
        if (uri.isNullOrBlank()) return
        chapterLoadJob = serviceScope.launch {
            val found = ChapterExtractor.extract(this@PlaybackService, uri)
            if (player.currentMediaItem?.mediaId == uri && found.isNotEmpty()) {
                currentChapters = found
                bridge.publishState { it.copy(chapters = found) }
            }
        }
    }

    private fun currentLoopMode(): LoopMode = when (player.repeatMode) {
        Player.REPEAT_MODE_ONE -> LoopMode.ONE
        Player.REPEAT_MODE_ALL -> LoopMode.ALL
        else -> LoopMode.OFF
    }

    private var cachedTimeline: androidx.media3.common.Timeline? = null
    private var cachedTitles: List<String> = emptyList()

    private fun syncStateSnapshot() {
        val item = player.currentMediaItem
        val uri = item?.mediaId
        val tracks = player.currentTracks
        val hasVideoTrack = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSupported }
        val hasAudioTrack = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
        val metadataMusic = item?.mediaMetadata?.mediaType == MediaMetadata.MEDIA_TYPE_MUSIC
        val isMusic = if (tracks.isEmpty) metadataMusic else (!hasVideoTrack && hasAudioTrack)

        val audioTracks = TrackSelectorHelper.extractTracks(tracks, C.TRACK_TYPE_AUDIO)
        val subTracks = TrackSelectorHelper.extractTracks(tracks, C.TRACK_TYPE_TEXT)
        val disabledTypes = player.trackSelectionParameters.disabledTrackTypes

        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val pos = player.currentPosition.coerceAtLeast(0L)
        val buf = player.bufferedPosition.coerceAtLeast(0L)
        val vs = player.videoSize
        val vf = player.videoFormat
        val af = player.audioFormat
        val meta = uri?.let { currentQueueMeta[it] }

        val badge = if (isMusic) {
            DecoderModeMapper.badgeLabel(decoderManager.activeAudioMode ?: decoderManager.audioMode)
        } else {
            DecoderModeMapper.badgeLabel(decoderManager.activeVideoMode ?: decoderManager.videoMode)
        }

        val queueTitles = if (cachedTimeline === player.currentTimeline) cachedTitles else {
            cachedTimeline = player.currentTimeline
            cachedTitles = (0 until player.mediaItemCount).map { i ->
                player.getMediaItemAt(i).mediaMetadata.title?.toString() ?: "Track #${i + 1}"
            }
            cachedTitles
        }

        val props = if (item != null) {
            MediaProperties(
                title = item.mediaMetadata.title?.toString().orEmpty(),
                path = meta?.relativePath?.ifBlank { uri.orEmpty() } ?: uri.orEmpty(),
                folderName = meta?.folderName.orEmpty(),
                sizeBytes = meta?.sizeBytes ?: 0L,
                durationMs = dur,
                width = vf?.width?.takeIf { it > 0 } ?: vs.width,
                height = vf?.height?.takeIf { it > 0 } ?: vs.height,
                videoCodec = listOfNotNull(vf?.sampleMimeType, vf?.codecs?.let { "($it)" }).joinToString(" "),
                audioCodec = listOfNotNull(
                    TrackSelectorHelper.friendlyCodec(af?.sampleMimeType, af?.codecs),
                    TrackSelectorHelper.friendlyChannels(af?.channelCount ?: 0),
                ).joinToString(" Â· "),
                frameRate = vf?.frameRate?.takeIf { it > 0f } ?: 0f,
                bitrateBps = vf?.bitrate?.takeIf { it > 0 } ?: af?.bitrate?.takeIf { it > 0 } ?: 0,
                sampleRateHz = af?.sampleRate?.takeIf { it > 0 } ?: 0,
                channelCount = af?.channelCount?.takeIf { it > 0 } ?: 0,
                dateModifiedSec = meta?.dateModifiedSec ?: 0L,
            )
        } else {
            null
        }

        bridge.publishProgress(pos, buf, dur)
        bridge.publishState {
            it.copy(
                isConnected = true,
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                playbackState = player.playbackState,
                currentUri = uri,
                currentTitle = item?.mediaMetadata?.title?.toString().orEmpty(),
                currentArtist = player.mediaMetadata.artist?.toString()
                    ?: item?.mediaMetadata?.artist?.toString().orEmpty(),
                currentFolderId = currentFolderId,
                isMusic = isMusic,
                isNetworkStream = currentIsNetwork,
                positionMs = pos,
                bufferedPositionMs = buf,
                durationMs = dur,
                speed = player.playbackParameters.speed,
                loopMode = currentLoopMode(),
                shuffleEnabled = player.shuffleModeEnabled,
                muted = muted,
                videoWidth = vs.width,
                videoHeight = vs.height,
                pixelWidthHeightRatio = vs.pixelWidthHeightRatio,
                activeDecoderBadge = badge,
                audioOffsetMs = audioOffsetMs,
                audioTracks = audioTracks,
                subtitleTracks = subTracks,
                audioDisabled = C.TRACK_TYPE_AUDIO in disabledTypes,
                subtitlesDisabled = C.TRACK_TYPE_TEXT in disabledTypes,
                queueTitles = queueTitles,
                currentQueueIndex = player.currentMediaItemIndex.coerceAtLeast(0),
                hasNext = player.hasNextMediaItem(),
                hasPrevious = player.hasPreviousMediaItem(),
                mediaProperties = props,
                chapters = currentChapters,
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopAll()
        }
    }

    fun stopAll() {
        queueJob?.cancel()
        saveCurrentPositionNow()
        player.stop()
        player.clearMediaItems()
        Handler(Looper.getMainLooper()).post { stopSelf() }
    }

    override fun onDestroy() {
        unregisterReceiver(screenOffReceiver)
        positionTickerJob?.cancel()
        saveCurrentPositionNow()
        bridge.detachService(this)
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        runCatching { decoderManager.detach() }
        player.removeListener(playerListener)
        player.release()
        audioFx.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "DPPlayer"
    }
}
