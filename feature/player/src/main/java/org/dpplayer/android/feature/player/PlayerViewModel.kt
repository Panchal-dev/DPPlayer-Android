package org.dpplayer.android.feature.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.media.PlaybackBridge
import org.dpplayer.android.core.media.PlaybackEngineState
import org.dpplayer.android.core.media.PlaybackServiceEvent
import org.dpplayer.android.core.media.scrub.SeekThumbnailExtractor
import org.dpplayer.android.core.media.workers.MediaTransformScheduler
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.AudioEffectCard
import org.dpplayer.android.core.model.AudioFxConfig
import org.dpplayer.android.core.model.BookmarkItem
import org.dpplayer.android.core.model.DecoderModeOption
import org.dpplayer.android.core.model.LongPressSpeedSteps
import org.dpplayer.android.core.model.LoopMode
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.OrientationMode
import org.dpplayer.android.core.model.PlayerAction
import org.dpplayer.android.core.model.PlaylistModel
import org.dpplayer.android.core.model.SleepTimerState
import org.dpplayer.android.core.model.StereoMode
import org.dpplayer.android.core.model.TrackInfo
import org.dpplayer.android.core.model.VideoColorFilter
import org.dpplayer.android.core.model.ChapterMarker
import org.dpplayer.android.core.model.OnlineSubtitleHit
import org.dpplayer.android.core.model.ZoomMode
import org.dpplayer.android.core.network.NetworkBrowserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import org.dpplayer.android.core.model.VideoPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Unidirectional MVI ViewModel for the entire DP Player screen.
 * Combines live PlaybackBridge state, DataStore AppSettings, Room Bookmarks/Favourites/Playlists,
 * SeekThumbnailExtractor, and ephemeral chrome/gesture state into a single immutable [PlayerUiState].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel(
    val bridge: PlaybackBridge,
    private val settingsRepo: SettingsRepository,
    private val playbackRepo: PlaybackDataRepository,
    private val seekExtractor: SeekThumbnailExtractor,
    private val transformScheduler: MediaTransformScheduler,
    private val networkRepo: NetworkBrowserRepository,
) : ViewModel() {

    private data class LocalPlayerState(
        val controlsVisible: Boolean = false,
        val chipRowExpanded: Boolean = false,
        val locked: Boolean = false,
        val inPip: Boolean = false,
        val zoomMode: ZoomMode = ZoomMode.FIT,
        val customZoomScale: Float = 1.0f,
        val panOffsetX: Float = 0f,
        val panOffsetY: Float = 0f,
        val mirror: Boolean = false,
        val verticalFlip: Boolean = false,
        val nightMode: Boolean = false,
        val videoDisplayEnabled: Boolean = true,
        val colorFilter: VideoColorFilter = VideoColorFilter(),
        val abPointA: Long = -1L,
        val abPointB: Long = -1L,
        val sleepTimer: SleepTimerState = SleepTimerState(),
        val orientationMode: OrientationMode = OrientationMode.AUTO,
        val longPressSpeedActive: Boolean = false,
        val compactSpeed: Boolean = false,
        val longPressSpeedValue: Float = LongPressSpeedSteps.DEFAULT,
        val gestureHud: GestureHudState? = null,
        val doubleTapFeedback: DoubleTapFeedback? = null,
        val bigCenterLabel: String? = null,
        val toastMessage: String? = null,
        val showSmartEnhanceRing: Boolean = false,
        val activePanel: PlayerPanel? = null,
        val scrubActive: Boolean = false,
        val filmstripExpanded: Boolean = false,
        val scrubFraction: Float = 0f,
        val scrubPosMs: Long = 0L,
        val scrubThumbX: Float = 0f,
    )

    private val local = MutableStateFlow(LocalPlayerState())
    private var autoHideJob: Job? = null
    private var toastJob: Job? = null
    private var bigLabelJob: Job? = null
    private var hudJob: Job? = null
    private var doubleTapJob: Job? = null
    private var enhanceRingJob: Job? = null

    private var preLongPressSpeed: Float = 1.0f
    private var controlsWereVisibleBeforeLongPress: Boolean = false
    private var lastObservedUri: String? = null
    private var doubleTapChainSide: Int = 0
    private var doubleTapChainSecs: Int = 0
    private var doubleTapChainUntilMs: Long = 0L

    private val currentUriFlow = bridge.engineState
        .map { it.currentUri }
        .distinctUntilChanged()

    private val bookmarksFlow: StateFlow<List<BookmarkItem>> = currentUriFlow
        .flatMapLatest { uri -> if (uri.isNullOrBlank()) flowOf(emptyList()) else playbackRepo.observeBookmarks(uri) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val isFavouriteFlow: StateFlow<Boolean> = currentUriFlow
        .flatMapLatest { uri -> if (uri.isNullOrBlank()) flowOf(false) else playbackRepo.observeIsFavourite(uri) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    private val playlistsFlow: StateFlow<List<PlaylistModel>> = playbackRepo.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val coreBundle = combine(
        bridge.engineState,
        settingsRepo.settingsFlow,
        bridge.audioFxConfig,
        bridge.bandFreqsHz,
        bridge.maxBandDb,
    ) { engine, settings, fx, freqs, maxDb ->
        EngineBundle(engine, settings, fx, freqs, maxDb)
    }

    private val metaBundle = combine(
        bookmarksFlow,
        playlistsFlow,
        isFavouriteFlow,
        seekExtractor.hasVideoFrames,
        seekExtractor.previewBitmap,
    ) { bms, pls, fav, hasFrames, bmp ->
        MetaBundle(bms, pls, fav, hasFrames, bmp)
    }

    val uiState: StateFlow<PlayerUiState> = combine(
        coreBundle,
        metaBundle,
        seekExtractor.filmstripFrames,
        local,
    ) { core, meta, filmstrip, l ->
        PlayerUiState(
            engine = core.engine,
            settings = core.settings,
            audioFx = core.fx,
            eqBandFreqsHz = core.freqs,
            eqMaxDb = core.maxDb,
            bookmarks = meta.bookmarks,
            playlists = meta.playlists,
            isFavourite = meta.isFavourite,
            controlsVisible = l.controlsVisible,
            chipRowExpanded = l.chipRowExpanded,
            locked = l.locked,
            inPip = l.inPip,
            zoomMode = l.zoomMode,
            customZoomScale = l.customZoomScale,
            panOffsetX = l.panOffsetX,
            panOffsetY = l.panOffsetY,
            mirror = l.mirror,
            verticalFlip = l.verticalFlip,
            nightMode = l.nightMode,
            videoDisplayEnabled = l.videoDisplayEnabled,
            colorFilter = l.colorFilter.copy(smartEnhance = core.settings.smartEnhanceEnabled),
            abPointA = l.abPointA,
            abPointB = l.abPointB,
            sleepTimer = l.sleepTimer,
            orientationMode = l.orientationMode,
            longPressSpeedActive = l.longPressSpeedActive,
            compactSpeed = l.compactSpeed,
            longPressSpeedValue = l.longPressSpeedValue,
            gestureHud = l.gestureHud,
            doubleTapFeedback = l.doubleTapFeedback,
            bigCenterLabel = l.bigCenterLabel,
            toastMessage = l.toastMessage,
            showSmartEnhanceRing = l.showSmartEnhanceRing,
            scrub = ScrubPreviewState(
                active = l.scrubActive,
                filmstripExpanded = l.filmstripExpanded,
                fraction = l.scrubFraction,
                positionMs = l.scrubPosMs,
                thumbX = l.scrubThumbX,
                hasFrames = meta.hasFrames,
                previewBitmap = meta.previewBitmap,
                filmstripFrames = filmstrip,
            ),
            activePanel = l.activePanel,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(),
    )

    init {
        observeEngineTransitionsAndLoops()
        observeServiceEvents()
    }

    private var videoKey: String? = null
    private var preferences = VideoPreferences()
    private var saveJob: Job? = null
    private suspend fun restoreVideo(uri: String) {
        flushVideoPreferences()
        videoKey = null
        val (key, saved) = settingsRepo.videoPreferences(uri)
        settingsRepo.isLoaded.first { it }
        if (bridge.engineState.value.currentUri != uri) {
            lastObservedUri = null
            return
        }
        val defaults = settingsRepo.settingsFlow.value
        videoKey = key
        preferences = saved
        local.update {
            it.copy(
                zoomMode = saved.zoom ?: defaults.defaultZoom,
                customZoomScale = saved.scale,
                panOffsetX = saved.panX, panOffsetY = saved.panY,
                mirror = saved.mirror, verticalFlip = saved.flip, nightMode = saved.night,
                colorFilter = saved.colors, orientationMode = saved.orientation ?: defaults.orientation,
                longPressSpeedValue = defaults.rememberedLongPressSpeed,
            )
        }
    }

    private fun rememberDisplay(zoomChanged: Boolean = false, orientationChanged: Boolean = false) {
        if (videoKey == null || lastObservedUri != bridge.engineState.value.currentUri) return
        val s = local.value
        preferences = preferences.copy(
            zoom = if (zoomChanged) s.zoomMode else preferences.zoom,
            scale = s.customZoomScale, panX = s.panOffsetX, panY = s.panOffsetY,
            mirror = s.mirror, flip = s.verticalFlip, night = s.nightMode, colors = s.colorFilter,
            orientation = if (orientationChanged) s.orientationMode else preferences.orientation,
        )
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(250)
            flushVideoPreferences()
        }
    }

    fun flushVideoPreferences() {
        val job = saveJob ?: return
        saveJob = null
        job.cancel()
        videoKey?.let { settingsRepo.saveVideoPreferences(it, preferences) }
    }

    private fun observeEngineTransitionsAndLoops() {
        // Playback may start asynchronously after buffering, a resume or a media-key event.
        viewModelScope.launch {
            bridge.engineState.map { it.isPlaying to it.isMusic }.distinctUntilChanged()
                .collect { scheduleAutoHide() }
        }
        // 1. Track media transitions & music-mode controls
        viewModelScope.launch {
            bridge.engineState
                .map { Triple(it.currentUri, it.durationMs, it.isMusic) }
                .distinctUntilChanged()
                .collect { (uri, _, isMusic) ->
                    if (uri != null && uri != lastObservedUri) {
                        val prevWasActive = lastObservedUri != null
                        lastObservedUri = uri
                        if (!isMusic) hideControls()
                        if (prevWasActive && local.value.sleepTimer.endOfVideo) {
                            bridge.pause()
                            local.update { it.copy(sleepTimer = SleepTimerState()) }
                            showToast("Sleep timer paused playback")
                        }
                        local.update { it.copy(abPointA = -1L, abPointB = -1L, filmstripExpanded = false, scrubActive = false) }
                        restoreVideo(uri)
                    }
                    if (isMusic && !local.value.controlsVisible && !local.value.inPip) {
                        local.update { it.copy(controlsVisible = true) }
                    }
                }
        }

        // 2. Open/release SeekThumbnailExtractor ONLY when video or preview settings actually change
        viewModelScope.launch {
            combine(
                bridge.engineState.map { Triple(it.currentUri, it.durationMs, it.isMusic) }.distinctUntilChanged(),
                settingsRepo.settingsFlow.map { Triple(it.enableSeekPreview, it.seekPreviewSize.widthDp, it.seekPreviewPrefetch) }.distinctUntilChanged(),
                local.map { it.videoDisplayEnabled }.distinctUntilChanged(),
            ) { media, previewCfg, videoOn -> Triple(media, previewCfg, videoOn) }
                .collect { (media, previewCfg, videoOn) ->
                    val (uri, durMs, isMusic) = media
                    val (enabled, widthDp, prefetch) = previewCfg
                    if (enabled && !isMusic && videoOn && durMs > 0L && !uri.isNullOrBlank()) {
                        seekExtractor.open(
                            uriString = uri,
                            videoDurationMs = durMs,
                            widthPx = (widthDp * 1.4f).toInt(),
                            enablePrefetch = prefetch,
                        )
                    } else {
                        seekExtractor.release()
                    }
                }
        }

        // 3. Lightweight A-B Repeat & Sleep Timer enforcement on decoupled progress clock
        viewModelScope.launch {
            bridge.progressState.collect { clock ->
                val a = local.value.abPointA
                val b = local.value.abPointB
                if (a >= 0L && b > a && clock.positionMs >= b) {
                    bridge.seekTo(a)
                }
                val st = local.value.sleepTimer
                if (st.active && !st.endOfVideo && st.expiresAtMs > 0L && System.currentTimeMillis() >= st.expiresAtMs) {
                    bridge.pause()
                    local.update { it.copy(sleepTimer = SleepTimerState()) }
                    showToast("Sleep timer expired")
                }
            }
        }
    }

    private fun observeServiceEvents() {
        viewModelScope.launch {
            bridge.events.collect { ev ->
                when (ev) {
                    is PlaybackServiceEvent.Toast -> showToast(ev.message)
                    is PlaybackServiceEvent.AutoFallback -> showToast(ev.message, 2800L)
                    is PlaybackServiceEvent.Error -> showToast(ev.message, 3500L)
                }
            }
        }
    }

    // -------------------- Controls Visibility & Auto-Hide --------------------

    fun toggleControls() {
        if (local.value.locked || local.value.inPip) return
        if (local.value.controlsVisible) hideControls() else showControls()
    }

    fun showControls(autoHide: Boolean = true) {
        if (local.value.locked || local.value.inPip || local.value.longPressSpeedActive) return
        local.update { it.copy(controlsVisible = true) }
        if (autoHide && !uiState.value.engine.isMusic) scheduleAutoHide()
        else autoHideJob?.cancel()
    }

    fun hideControls() {
        autoHideJob?.cancel()
        local.update { it.copy(controlsVisible = false, chipRowExpanded = false) }
    }

    private var touching = false

    fun onTouchStateChanged(active: Boolean) {
        touching = active
        if (active) autoHideJob?.cancel() else scheduleAutoHide()
    }

    private fun canAutoHide(): Boolean {
        val s = local.value
        val engine = bridge.engineState.value
        return !touching && s.controlsVisible && !s.locked && !s.inPip &&
            engine.isPlaying && !engine.isMusic && s.activePanel == null &&
            !s.scrubActive && !s.filmstripExpanded && !s.longPressSpeedActive
    }

    fun scheduleAutoHide() {
        autoHideJob?.cancel()
        if (!canAutoHide()) return
        autoHideJob = viewModelScope.launch {
            delay(controlTimeoutMillis(settingsRepo.settingsFlow.value.controlsTimeoutSec))
            if (canAutoHide()) local.update { it.copy(controlsVisible = false, chipRowExpanded = false) }
        }
    }

    fun toggleChipRowExpanded() {
        local.update { it.copy(chipRowExpanded = !it.chipRowExpanded) }
        scheduleAutoHide()
    }

    // -------------------- Panels & Dialogs --------------------

    fun openPanel(panel: PlayerPanel) {
        autoHideJob?.cancel()
        val keepControlsBehind = panel is PlayerPanel.CustomiseItems
        local.update {
            it.copy(
                activePanel = panel,
                controlsVisible = keepControlsBehind,
                scrubActive = false,
                filmstripExpanded = false,
            )
        }
        if (panel is PlayerPanel.AudioEffect && !uiState.value.settings.fxBadgeSeen) {
            viewModelScope.launch { settingsRepo.update { it.copy(fxBadgeSeen = true) } }
        }
    }

    fun closePanel() {
        local.update { it.copy(activePanel = null) }
        if (!local.value.locked && !local.value.inPip) showControls()
    }

    // -------------------- Transport & Tool Actions --------------------

    fun togglePlayPause() {
        bridge.togglePlayPause()
        scheduleAutoHide()
    }

    fun skipNext() {
        bridge.skipNext()
        scheduleAutoHide()
    }

    fun skipPrevious() {
        bridge.skipPrevious()
        scheduleAutoHide()
    }

    fun toggleRemainingTime() {
        viewModelScope.launch {
            settingsRepo.update { it.copy(showRemainingTime = !it.showRemainingTime) }
        }
        scheduleAutoHide()
    }

    fun setLocked(isLocked: Boolean) {
        autoHideJob?.cancel()
        local.update {
            it.copy(
                locked = isLocked,
                controlsVisible = !isLocked,
                activePanel = null,
                chipRowExpanded = false,
                scrubActive = false,
                filmstripExpanded = false,
            )
        }
        if (!isLocked) {
            showToast("Screen unlocked")
            scheduleAutoHide()
        }
    }

    fun onPipModeChanged(inPip: Boolean) {
        if (inPip) {
            autoHideJob?.cancel()
            if (local.value.longPressSpeedActive) endLongPressSpeed()
            seekExtractor.endScrub()
            local.update {
                it.copy(
                    inPip = true,
                    controlsVisible = false,
                    activePanel = null,
                    gestureHud = null,
                    doubleTapFeedback = null,
                    bigCenterLabel = null,
                    toastMessage = null,
                    scrubActive = false,
                    filmstripExpanded = false,
                )
            }
        } else {
            local.update { it.copy(inPip = false) }
            if (!local.value.locked) showControls()
        }
    }

    fun performAction(action: PlayerAction, onScreenshot: () -> Unit, onOrientationCycle: (OrientationMode) -> Unit) {
        when (action) {
            PlayerAction.SPEED -> openPanel(PlayerPanel.Speed)
            PlayerAction.EQUALIZER -> openPanel(PlayerPanel.AudioEffect(initialTab = 1))
            PlayerAction.AUDIO_FX -> openPanel(PlayerPanel.AudioEffect(initialTab = 0))
            PlayerAction.SCREENSHOT -> onScreenshot()
            PlayerAction.SLEEP -> openPanel(PlayerPanel.SleepTimer)
            PlayerAction.CUSTOMISE -> openPanel(PlayerPanel.CustomiseItems)
            PlayerAction.NIGHT -> {
                val next = !local.value.nightMode
                local.update { it.copy(nightMode = next) }
                rememberDisplay()
                showToast(if (next) "Night mode enabled" else "Night mode disabled")
            }
            PlayerAction.AB_REPEAT -> handleAbRepeatTap()
            PlayerAction.LOOP -> {
                val mode = bridge.cycleLoopMode()
                showToast(mode.label)
            }
            PlayerAction.SHUFFLE -> {
                val on = bridge.toggleShuffle()
                showToast(if (on) "Shuffle enabled" else "Shuffle disabled")
            }
            PlayerAction.MIRROR -> {
                val next = !local.value.mirror
                local.update { it.copy(mirror = next) }
                rememberDisplay()
                showToast(if (next) "Mirror mode enabled" else "Mirror mode disabled")
            }
            PlayerAction.VFLIP -> {
                val next = !local.value.verticalFlip
                local.update { it.copy(verticalFlip = next) }
                rememberDisplay()
                showToast(if (next) "Vertical flip enabled" else "Vertical flip disabled")
            }
            PlayerAction.MUTE -> {
                val next = !uiState.value.engine.muted
                bridge.setMuted(next)
                showToast(if (next) "Muted" else "Unmuted")
            }
            PlayerAction.BG_PLAY -> {
                val next = !uiState.value.settings.backgroundPlayEnabled
                viewModelScope.launch { settingsRepo.update { it.copy(backgroundPlayEnabled = next) } }
                showToast(if (next) "Background playback enabled." else "Background playback disabled.")
            }
            PlayerAction.ROTATE -> {
                val next = local.value.orientationMode.nextCycle()
                local.update { it.copy(orientationMode = next) }
                rememberDisplay(orientationChanged = true)
                onOrientationCycle(next)
                showToast("Rotation: ${next.label}")
            }
        }
        scheduleAutoHide()
    }

    private fun handleAbRepeatTap() {
        val pos = bridge.progressState.value.positionMs
        val a = local.value.abPointA
        val b = local.value.abPointB
        when {
            a < 0L -> {
                local.update { it.copy(abPointA = pos, abPointB = -1L) }
                showToast("A point set: ${MediaFormatters.formatTime(pos)}")
            }
            b < 0L && pos > a + 500L -> {
                local.update { it.copy(abPointB = pos) }
                bridge.seekTo(a)
                showToast("A-B loop: ${MediaFormatters.formatTime(a)} -> ${MediaFormatters.formatTime(pos)}")
            }
            else -> {
                local.update { it.copy(abPointA = -1L, abPointB = -1L) }
                showToast("A-B repeat cleared")
            }
        }
    }

    fun setSleepTimer(minutes: Int, endOfVideo: Boolean) {
        val state = when {
            endOfVideo -> SleepTimerState(active = true, endOfVideo = true, expiresAtMs = 0L)
            minutes > 0 -> SleepTimerState(active = true, endOfVideo = false, expiresAtMs = System.currentTimeMillis() + minutes * 60_000L)
            else -> SleepTimerState()
        }
        local.update { it.copy(sleepTimer = state) }
        val msg = when {
            endOfVideo -> "Sleep timer: End of video"
            minutes > 0 -> "Sleep timer set for $minutes min"
            else -> "Sleep timer off"
        }
        showToast(msg)
        closePanel()
    }

    // -------------------- Zoom, Video Display & Smart Enhance --------------------

    fun cycleZoomMode() {
        val next = local.value.zoomMode.nextCycle()
        setZoomMode(next, announce = true)
        scheduleAutoHide()
    }

    fun setZoomMode(mode: ZoomMode, announce: Boolean = true) {
        val scale = if (mode == ZoomMode.CUSTOM && local.value.customZoomScale == 1.0f) 1.25f else local.value.customZoomScale
        local.update { it.copy(zoomMode = mode, customZoomScale = scale, panOffsetX = 0f, panOffsetY = 0f) }
        rememberDisplay(zoomChanged = true)
        if (announce) {
            val label = if (mode == ZoomMode.CUSTOM) "${(scale * 100f).roundToInt()}%" else mode.bigCenterText
            showBigCenterLabel(label)
        }
    }

    private var viewport = VideoViewport(1f, 1f, 1f, 1f)

    fun onFrameMeasured(fw: Float, fh: Float, width: Float, height: Float) {
        if (width > 0f && height > 0f) viewport = VideoViewport(fw, fh, width, height)
    }

    fun onPinchZoom(scaleFactor: Float) = onPinchZoomAndPan(scaleFactor, 0f, 0f)

    fun onPinchZoomAndPan(scaleFactor: Float, panDx: Float, panDy: Float) {
        val cur = local.value
        val base = when (cur.zoomMode) {
            ZoomMode.CUSTOM -> cur.customZoomScale
            ZoomMode.CROP -> viewport.cropScale
            ZoomMode.ORIGINAL_100 -> bridge.engineState.value.videoWidth.takeIf { it > 0 }?.let {
                it / viewport.fitWidth
            } ?: 1f
            else -> 1f
        }
        val next = (base * scaleFactor).coerceIn(0.25f, 6.0f)
        val nx = viewport.pan(cur.panOffsetX, panDx, viewport.fitWidth, viewport.width, next)
        val ny = viewport.pan(cur.panOffsetY, panDy, viewport.fitHeight, viewport.height, next)
        local.update { it.copy(zoomMode = ZoomMode.CUSTOM, customZoomScale = next, panOffsetX = nx, panOffsetY = ny) }
        rememberDisplay(zoomChanged = true)
        if (kotlin.math.abs(scaleFactor - 1f) > 0.004f) {
            showBigCenterLabel("${(next * 100f).roundToInt()}%", durationMs = 700L)
        }
    }

    fun jumpToChapter(chapter: ChapterMarker) {
        bridge.seekTo(chapter.startMs)
        showToast(chapter.title)
    }

    fun skipIntroOrNextChapter() {
        val chapters = uiState.value.engine.chapters
        val pos = bridge.progressState.value.positionMs
        val nextChapter = chapters.firstOrNull { it.startMs > pos + 2_000L }
        if (nextChapter != null) {
            jumpToChapter(nextChapter)
        } else {
            bridge.seekBy(85_000L)
            showToast("Skipped +85s")
        }
    }

    suspend fun searchOnlineSubtitles(query: String, languageCode: String): Result<List<OnlineSubtitleHit>> =
        runCatching { networkRepo.searchOnlineSubtitles(query, languageCode) }

    suspend fun downloadAndAttachSubtitle(hit: OnlineSubtitleHit): Result<Unit> = runCatching {
        val uri = networkRepo.downloadOnlineSubtitle(hit)
        bridge.addExternalSubtitle(uri, hit.fileName)
    }

    fun toggleSmartEnhance() {
        val next = !uiState.value.settings.smartEnhanceEnabled
        viewModelScope.launch { settingsRepo.update { it.copy(smartEnhanceEnabled = next) } }
        enhanceRingJob?.cancel()
        local.update { it.copy(showSmartEnhanceRing = true) }
        enhanceRingJob = viewModelScope.launch {
            delay(1100L)
            local.update { it.copy(showSmartEnhanceRing = false) }
        }
        showToast(if (next) "Smart Enhance enabled." else "Smart Enhance disabled.")
    }

    fun updateColorFilter(transform: (VideoColorFilter) -> VideoColorFilter) {
        local.update { it.copy(colorFilter = transform(it.colorFilter)) }
        rememberDisplay()
    }

    fun setVideoDisplayEnabled(enabled: Boolean) {
        local.update { it.copy(videoDisplayEnabled = enabled) }
        bridge.setVideoDisplayEnabled(enabled)
    }

    // -------------------- Gestures: Double-Tap Chain, Brightness/Volume/Seek, Long-Press Speed --------------------

    fun onDoubleTapZone(zone: Int) { // -1 left, 0 center, +1 right
        val s = uiState.value.settings
        if (local.value.locked || !s.enableDoubleTap) return
        if (zone == 0) {
            togglePlayPause()
            return
        }
        val stepSec = s.seekStepSec.coerceIn(1, 60)
        val now = System.currentTimeMillis()
        if (now < doubleTapChainUntilMs && doubleTapChainSide == zone) {
            doubleTapChainSecs += stepSec
        } else {
            doubleTapChainSide = zone
            doubleTapChainSecs = stepSec
        }
        doubleTapChainUntilMs = now + 750L
        bridge.seekBy(zone * stepSec * 1000L)

        doubleTapJob?.cancel()
        local.update { it.copy(doubleTapFeedback = DoubleTapFeedback(zone, doubleTapChainSecs)) }
        doubleTapJob = viewModelScope.launch {
            delay(750L)
            local.update { it.copy(doubleTapFeedback = null) }
            doubleTapChainSecs = 0
        }
    }

    fun isInDoubleTapChain(zone: Int): Boolean =
        zone != 0 && System.currentTimeMillis() < doubleTapChainUntilMs && doubleTapChainSide == zone

    fun showGestureHud(kind: GestureHudKind, title: String, subtitle: String, percent: Int? = null, autoHideMs: Long = 0L) {
        hudJob?.cancel()
        local.update { it.copy(gestureHud = GestureHudState(kind, title, subtitle, percent)) }
        if (autoHideMs > 0L) {
            hudJob = viewModelScope.launch {
                delay(autoHideMs)
                local.update { it.copy(gestureHud = null) }
            }
        }
    }

    fun clearGestureHud(delayMs: Long = 450L) {
        hudJob?.cancel()
        hudJob = viewModelScope.launch {
            delay(delayMs)
            local.update { it.copy(gestureHud = null) }
        }
    }

    /**
     * Long-Press Speed (0.25x..4.0x, globally remembered across all videos & restarts).
     */
    private var compactJob: Job? = null
    private var lastSpeedMotion = 0L
    private var lastDrag = 0f

    private fun expandSpeedBar() {
        lastSpeedMotion = android.os.SystemClock.uptimeMillis()
        if (local.value.compactSpeed) local.update { it.copy(compactSpeed = false) }
        if (compactJob?.isActive == true) return
        compactJob = viewModelScope.launch {
            while (local.value.longPressSpeedActive) {
                val remaining = lastSpeedMotion + LongPressSpeedSteps.COMPACT_AFTER_MS - android.os.SystemClock.uptimeMillis()
                if (remaining <= 0L) {
                    local.update { it.copy(compactSpeed = true) }
                    break
                }
                delay(remaining)
            }
        }
    }

    fun startLongPressSpeed(): Boolean {
        val st = uiState.value
        if (st.locked || st.inPip || !st.settings.longPressSpeedEnabled || !st.engine.isPlaying || st.activePanel != null) {
            return false
        }
        preLongPressSpeed = st.engine.speed
        controlsWereVisibleBeforeLongPress = st.controlsVisible
        val startSpeed = LongPressSpeedSteps.snap(st.settings.rememberedLongPressSpeed)
        autoHideJob?.cancel()
        bridge.setSpeed(startSpeed, persistPerFile = false)
        local.update {
            it.copy(
                longPressSpeedActive = true,
                longPressSpeedValue = startSpeed,
                controlsVisible = false,
                gestureHud = null,
            )
        }
        lastDrag = 0f
        expandSpeedBar()
        return true
    }

    fun updateLongPressSpeedDrag(deltaX: Float, surfaceWidthPx: Float): Boolean {
        if (!local.value.longPressSpeedActive || !uiState.value.settings.longPressDragEnabled) return false
        val baseSpeed = uiState.value.settings.rememberedLongPressSpeed
        val snapped = computeDraggedLongPressSpeed(baseSpeed, deltaX, surfaceWidthPx)
        if (kotlin.math.abs(deltaX - lastDrag) >= surfaceWidthPx * .005f || snapped != local.value.longPressSpeedValue) {
            lastDrag = deltaX
            expandSpeedBar()
        }
        if (snapped != local.value.longPressSpeedValue) {
            bridge.setSpeed(snapped, persistPerFile = false)
            local.update { it.copy(longPressSpeedValue = snapped) }
            return true // caller triggers CLOCK_TICK haptic
        }
        return false
    }

    fun endLongPressSpeed() {
        if (!local.value.longPressSpeedActive) return
        val finalSpeed = LongPressSpeedSteps.snap(local.value.longPressSpeedValue)
        val revert = uiState.value.settings.longPressRevertOnRelease

        // Remember globally across all videos and app restarts!
        if (finalSpeed != uiState.value.settings.rememberedLongPressSpeed) {
            viewModelScope.launch {
                settingsRepo.update { it.copy(rememberedLongPressSpeed = finalSpeed) }
            }
        }
        if (revert) {
            bridge.setSpeed(preLongPressSpeed, persistPerFile = false)
        } else {
            bridge.setSpeed(finalSpeed, persistPerFile = true)
        }
        compactJob?.cancel()
        local.update { it.copy(longPressSpeedActive = false, compactSpeed = false) }
        if (controlsWereVisibleBeforeLongPress && !local.value.locked && !local.value.inPip) {
            showControls()
        }
    }

    // -------------------- Seekbar Preview & YouTube-Style Swipe-Up Filmstrip --------------------

    fun onSeekScrubStart(fraction: Float, thumbX: Float) {
        autoHideJob?.cancel()
        val dur = uiState.value.engine.durationMs
        val pos = (dur * fraction.coerceIn(0f, 1f)).toLong()
        seekExtractor.beginScrub()
        seekExtractor.requestFrameAt(pos)
        local.update {
            it.copy(
                scrubActive = true,
                scrubFraction = fraction.coerceIn(0f, 1f),
                scrubPosMs = pos,
                scrubThumbX = thumbX,
            )
        }
    }

    fun onSeekScrubMove(fraction: Float, thumbX: Float) {
        val dur = uiState.value.engine.durationMs
        val clamped = fraction.coerceIn(0f, 1f)
        val pos = (dur * clamped).toLong()
        seekExtractor.requestFrameAt(pos)
        local.update {
            it.copy(
                scrubFraction = clamped,
                scrubPosMs = pos,
                scrubThumbX = thumbX,
            )
        }
    }

    fun onPromoteToFilmstrip() {
        if (!uiState.value.settings.enableSwipeUpFilmstrip) return
        val pos = local.value.scrubPosMs
        seekExtractor.loadFilmstrip(centerMs = pos, frameCount = 20)
        local.update { it.copy(filmstripExpanded = true, scrubActive = false) }
    }

    fun onFilmstripPositionChanged(posMs: Long) {
        val dur = uiState.value.engine.durationMs.coerceAtLeast(1L)
        val clamped = posMs.coerceIn(0L, dur)
        seekExtractor.requestFrameAt(clamped)
        local.update {
            it.copy(
                scrubPosMs = clamped,
                scrubFraction = clamped.toFloat() / dur,
            )
        }
    }

    fun onFilmstripConfirmSeek(posMs: Long) {
        bridge.seekTo(posMs)
        seekExtractor.endScrub()
        local.update { it.copy(filmstripExpanded = false, scrubActive = false) }
        scheduleAutoHide()
    }

    fun onCloseFilmstrip() {
        seekExtractor.endScrub()
        local.update { it.copy(filmstripExpanded = false, scrubActive = false) }
        scheduleAutoHide()
    }

    fun onSeekScrubEnd(fraction: Float) {
        val dur = uiState.value.engine.durationMs
        val pos = (dur * fraction.coerceIn(0f, 1f)).toLong()
        bridge.seekTo(pos)
        seekExtractor.endScrub()
        local.update { it.copy(scrubActive = false) }
        scheduleAutoHide()
    }

    // -------------------- Panel Actions (AudioFx, Speed, Tracks, Bookmarks, Playlists, Cut, Customise) --------------------

    fun selectAudioEffectCard(card: AudioEffectCard) {
        val cur = uiState.value.audioFx
        bridge.applyAudioFx(
            cur.copy(
                card = card,
                eqEnabled = card != AudioEffectCard.ORIGINAL,
                presetIndex = -1,
                bandsDb = card.bandsDb,
                bassBoostPct = card.bassPct,
                virtualizerPct = card.virtPct,
            )
        )
    }

    fun updateAudioFx(transform: (AudioFxConfig) -> AudioFxConfig) {
        bridge.applyAudioFx(transform(uiState.value.audioFx))
    }

    fun setPlaybackSpeed(speed: Float) = bridge.setSpeed(speed, persistPerFile = true)

    fun selectDecoder(option: DecoderModeOption) {
        val isNet = uiState.value.engine.isNetworkStream
        bridge.setDecoderMode(option, isNet)
        showToast(option.label)
        closePanel()
    }

    fun toggleSwAudioDecoder(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.update { it.copy(swAudioDecoderFirst = enabled) } }
    }

    fun selectStereoMode(mode: StereoMode) = bridge.setStereoMode(mode)

    fun bumpAudioSync(deltaMs: Long) {
        val next = (uiState.value.engine.audioOffsetMs + deltaMs).coerceIn(-5_000L, 5_000L)
        bridge.setAudioOffsetMs(next)
    }

    fun toggleAvSync(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.update { it.copy(avSyncEnabled = enabled) } }
    }

    fun selectAudioTrack(track: TrackInfo?) = bridge.selectAudioTrack(track)
    fun selectSubtitleTrack(track: TrackInfo?) = bridge.selectSubtitleTrack(track)
    fun setSubtitleAuto() = bridge.setSubtitleAuto()

    fun updateSubtitleSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    fun setSubtitleTextSizeSp(sizeSp: Int) {
        val clamped = sizeSp.coerceIn(10, 60)
        val equivFraction = (clamped / 22f * 0.060f).coerceIn(0.03f, 0.14f)
        viewModelScope.launch {
            settingsRepo.update {
                it.copy(
                    subtitleTextSizeSp = clamped,
                    subtitleSizePreset = org.dpplayer.android.core.model.SubtitleSizePreset.CUSTOM,
                    subtitleCustomFraction = equivFraction,
                )
            }
        }
    }

    fun bumpSubtitleSyncMs(deltaMs: Long) {
        viewModelScope.launch {
            settingsRepo.update { s ->
                val next = (s.subtitleSyncOffsetMs + deltaMs).coerceIn(-30_000L, 30_000L)
                s.copy(subtitleSyncOffsetMs = next)
            }
        }
    }

    fun resetSubtitleSync() {
        viewModelScope.launch { settingsRepo.update { it.copy(subtitleSyncOffsetMs = 0L) } }
        showToast("Subtitle sync reset to 0.0s")
    }

    fun bumpSubtitleSpeedPct(deltaPct: Float) {
        viewModelScope.launch {
            settingsRepo.update { s ->
                val next = (((s.subtitleSpeedPercent + deltaPct) * 10f).roundToInt() / 10f).coerceIn(50f, 200f)
                s.copy(subtitleSpeedPercent = next)
            }
        }
    }

    fun resetSubtitleSpeed() {
        viewModelScope.launch { settingsRepo.update { it.copy(subtitleSpeedPercent = 100.0f) } }
        showToast("Subtitle speed reset to 100.0%")
    }

    fun setSubtitleSizeFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0.03f, 0.13f)
        viewModelScope.launch {
            settingsRepo.update {
                it.copy(
                    subtitleSizePreset = org.dpplayer.android.core.model.SubtitleSizePreset.CUSTOM,
                    subtitleCustomFraction = clamped,
                )
            }
        }
    }

    fun addExternalSubtitle(uri: Uri, label: String) = bridge.addExternalSubtitle(uri, label)
    fun addExternalAudio(uri: Uri, label: String) = bridge.addExternalAudio(uri, label)

    fun addBookmarkAtCurrentPosition() {
        val uri = uiState.value.engine.currentUri ?: return
        val pos = bridge.progressState.value.positionMs
        viewModelScope.launch {
            playbackRepo.addBookmark(uri, pos)
            showToast("Bookmark added at ${MediaFormatters.formatTime(pos)}")
        }
    }

    fun removeBookmark(id: Long) {
        viewModelScope.launch { playbackRepo.removeBookmark(id) }
    }

    fun clearBookmarks() {
        val uri = uiState.value.engine.currentUri ?: return
        viewModelScope.launch { playbackRepo.clearBookmarks(uri) }
    }

    fun toggleFavourite() {
        val uri = uiState.value.engine.currentUri ?: return
        viewModelScope.launch {
            val added = playbackRepo.toggleFavourite(uri)
            showToast(if (added) "Added to Favourites" else "Removed from Favourites")
        }
    }

    fun addCurrentToPlaylist(playlistId: Long, playlistName: String) {
        val uri = uiState.value.engine.currentUri ?: return
        viewModelScope.launch {
            playbackRepo.addToPlaylist(playlistId, uri)
            showToast("Added to $playlistName")
            closePanel()
        }
    }

    fun createPlaylistAndAddCurrent(name: String) {
        val uri = uiState.value.engine.currentUri ?: return
        viewModelScope.launch {
            val id = playbackRepo.createPlaylist(name)
            if (id > 0L) {
                playbackRepo.addToPlaylist(id, uri)
                showToast("Added to $name")
            }
            closePanel()
        }
    }

    fun startCutTrim(startMs: Long, endMs: Long) {
        val eng = uiState.value.engine
        val uri = eng.currentUri ?: return
        transformScheduler.enqueueCut(uri, eng.currentTitle.ifBlank { "video" }, startMs, endMs)
        showToast("Trimming video in background -> Movies/My Cropped and Trimmed Videos", 3000L)
        closePanel()
    }

    fun toggleShortcutVisibility(action: PlayerAction, enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.update { s ->
                val next = if (enabled) s.visibleShortcuts + action.key else s.visibleShortcuts - action.key
                s.copy(visibleShortcuts = next)
            }
        }
    }

    fun toggleQuickChipsVisible(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.update { it.copy(showQuickChips = enabled) } }
    }

    // -------------------- Feedback Helpers --------------------

    fun showToast(message: String, durationMs: Long = 2_000L) {
        toastJob?.cancel()
        local.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(durationMs)
            local.update { it.copy(toastMessage = null) }
        }
    }

    fun showBigCenterLabel(label: String, durationMs: Long = 1_000L) {
        bigLabelJob?.cancel()
        local.update { it.copy(bigCenterLabel = label) }
        bigLabelJob = viewModelScope.launch {
            delay(durationMs)
            local.update { it.copy(bigCenterLabel = null) }
        }
    }

    override fun onCleared() {
        flushVideoPreferences()
        seekExtractor.release()
        super.onCleared()
    }

    private data class EngineBundle(
        val engine: PlaybackEngineState,
        val settings: AppSettings,
        val fx: AudioFxConfig,
        val freqs: List<Int>,
        val maxDb: Int,
    )

    private data class MetaBundle(
        val bookmarks: List<BookmarkItem>,
        val playlists: List<PlaylistModel>,
        val isFavourite: Boolean,
        val hasFrames: Boolean,
        val previewBitmap: android.graphics.Bitmap?,
    )

    companion object {
        internal fun controlTimeoutMillis(seconds: Int) = seconds.coerceIn(3, 5) * 1000L

        fun computeDraggedLongPressSpeed(baseSpeed: Float, deltaX: Float, widthPx: Float): Float {
            val safeW = widthPx.coerceAtLeast(1f)
            val raw = baseSpeed + (deltaX / safeW) * 4.0f
            return LongPressSpeedSteps.snap(raw)
        }
    }
}


// Pan is expressed as a fraction of the viewport so that it survives rotation.
internal data class VideoViewport(val fw: Float, val fh: Float, val width: Float, val height: Float) {
    private val fit = minOf(width / fw, height / fh)
    val fitWidth = fw * fit
    val fitHeight = fh * fit
    val cropScale = maxOf(width / fitWidth, height / fitHeight)

    fun pan(old: Float, delta: Float, frame: Float, screen: Float, scale: Float): Float {
        val limit = ((frame * scale - screen) / (2f * screen)).coerceAtLeast(0f)
        return (old + delta / screen).coerceIn(-limit, limit)
    }
}
