@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media

import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import org.dpplayer.android.core.model.AudioFxConfig
import org.dpplayer.android.core.model.ChapterMarker
import org.dpplayer.android.core.model.DecoderModeOption
import org.dpplayer.android.core.model.LoopMode
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.MediaProperties
import org.dpplayer.android.core.model.StereoMode
import org.dpplayer.android.core.model.TrackInfo
import org.dpplayer.android.core.model.YouTubeStreamOption
import org.dpplayer.android.core.model.YouTubeVideoInfo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** High-frequency playback clock decoupled from [PlaybackEngineState] so watching video causes 0 UI recompositions. */
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
)

/** Immutable snapshot of live playback state exposed from PlaybackService -> UI (MVI). */
data class PlaybackEngineState(
    val isConnected: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val currentUri: String? = null,
    val currentTitle: String = "",
    val currentArtist: String = "",
    val currentFolderId: String? = null,
    val isMusic: Boolean = false,
    val isNetworkStream: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val loopMode: LoopMode = LoopMode.OFF,
    val shuffleEnabled: Boolean = false,
    val muted: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val pixelWidthHeightRatio: Float = 1f,
    val activeDecoderBadge: String = "HW+",
    val audioOffsetMs: Long = 0L,
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val audioDisabled: Boolean = false,
    val subtitlesDisabled: Boolean = false,
    val queueTitles: List<String> = emptyList(),
    val currentQueueIndex: Int = 0,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val mediaProperties: MediaProperties? = null,
    val chapters: List<ChapterMarker> = emptyList(),
)

sealed class PlaybackServiceEvent {
    data class Toast(val message: String) : PlaybackServiceEvent()
    data class AutoFallback(val target: String, val message: String) : PlaybackServiceEvent()
    data class Error(val message: String) : PlaybackServiceEvent()
}

/**
 * Koin singleton bridge connecting PlaybackService and PlayerViewModel without static Activity leaks.
 */
class PlaybackBridge {

    @Volatile
    private var serviceRef: PlaybackService? = null

    private val _exoPlayer = MutableStateFlow<ExoPlayer?>(null)
    val exoPlayer: StateFlow<ExoPlayer?> = _exoPlayer.asStateFlow()

    private val _engineState = MutableStateFlow(PlaybackEngineState())
    val engineState: StateFlow<PlaybackEngineState> = _engineState.asStateFlow()

    private val _progressState = MutableStateFlow(PlaybackProgress())
    val progressState: StateFlow<PlaybackProgress> = _progressState.asStateFlow()

    private val _audioFxConfig = MutableStateFlow(AudioFxConfig())
    val audioFxConfig: StateFlow<AudioFxConfig> = _audioFxConfig.asStateFlow()

    private val _bandFreqsHz = MutableStateFlow(AudioFxConfig.DEFAULT_FREQS_HZ)
    val bandFreqsHz: StateFlow<List<Int>> = _bandFreqsHz.asStateFlow()

    private val _maxBandDb = MutableStateFlow(15)
    val maxBandDb: StateFlow<Int> = _maxBandDb.asStateFlow()

    private val _events = MutableSharedFlow<PlaybackServiceEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<PlaybackServiceEvent> = _events.asSharedFlow()

    internal fun attachService(service: PlaybackService, player: ExoPlayer) {
        serviceRef = service
        _exoPlayer.value = player
        _engineState.value = _engineState.value.copy(isConnected = true)
    }

    internal fun updatePlayerInstance(player: ExoPlayer) {
        _exoPlayer.value = player
    }

    internal fun detachService(service: PlaybackService) {
        if (serviceRef === service) {
            serviceRef = null
            _exoPlayer.value = null
            _engineState.value = PlaybackEngineState(isConnected = false)
            _progressState.value = PlaybackProgress()
        }
    }

    internal fun publishState(transform: (PlaybackEngineState) -> PlaybackEngineState) {
        _engineState.value = transform(_engineState.value)
    }

    internal fun publishProgress(positionMs: Long, bufferedPositionMs: Long, durationMs: Long) {
        val cur = _progressState.value
        if (cur.positionMs == positionMs && cur.bufferedPositionMs == bufferedPositionMs && cur.durationMs == durationMs) return
        _progressState.value = PlaybackProgress(positionMs, bufferedPositionMs, durationMs)
    }

    internal fun publishAudioFx(cfg: AudioFxConfig, freqs: List<Int>, maxDb: Int) {
        _audioFxConfig.value = cfg
        _bandFreqsHz.value = freqs
        _maxBandDb.value = maxDb
    }

    internal fun emitEvent(event: PlaybackServiceEvent) {
        _events.tryEmit(event)
    }

    // -------------------- Commands delegated safely to PlaybackService --------------------

    fun playItems(items: List<MediaItemModel>, startIndex: Int, folderId: String? = null, explicitResume: Boolean = false) {
        serviceRef?.playQueue(items, startIndex, folderId, explicitResume)
    }

    fun playSingleUri(uri: Uri, title: String, isAudio: Boolean = false, isNetwork: Boolean = false) {
        serviceRef?.playSingleUri(uri, title, isAudio, isNetwork)
    }

    fun playYouTubeOption(info: YouTubeVideoInfo, option: YouTubeStreamOption) {
        serviceRef?.playYouTubeOption(info, option)
    }

    fun togglePlayPause() = serviceRef?.togglePlayPause()
    fun play() = serviceRef?.play()
    fun pause() = serviceRef?.pause()
    fun seekTo(positionMs: Long) = serviceRef?.seekTo(positionMs)
    fun seekBy(deltaMs: Long) = serviceRef?.seekBy(deltaMs)
    fun skipNext() = serviceRef?.skipNext()
    fun skipPrevious() = serviceRef?.skipPrevious()
    fun skipToQueueIndex(index: Int) = serviceRef?.skipToQueueIndex(index)
    fun setSpeed(speed: Float, persistPerFile: Boolean = true) = serviceRef?.setSpeed(speed, persistPerFile)
    fun cycleLoopMode(): LoopMode = serviceRef?.cycleLoopMode() ?: LoopMode.OFF
    fun toggleShuffle(): Boolean = serviceRef?.toggleShuffle() ?: false
    fun setMuted(muted: Boolean) = serviceRef?.setMuted(muted)
    fun setVideoDisplayEnabled(enabled: Boolean) = serviceRef?.setVideoDisplayEnabled(enabled)
    fun setDecoderMode(option: DecoderModeOption, isNetwork: Boolean) = serviceRef?.setDecoderMode(option, isNetwork)
    fun setAudioOffsetMs(offsetMs: Long) = serviceRef?.setAudioOffsetMs(offsetMs)
    fun setStereoMode(mode: StereoMode) = serviceRef?.setStereoMode(mode)
    fun applyAudioFx(config: AudioFxConfig) = serviceRef?.applyAudioFx(config)
    fun selectAudioTrack(track: TrackInfo?) = serviceRef?.selectAudioTrack(track)
    fun selectSubtitleTrack(track: TrackInfo?) = serviceRef?.selectSubtitleTrack(track)
    fun setSubtitleAuto() = serviceRef?.setSubtitleAuto()
    fun addExternalSubtitle(uri: Uri, label: String) = serviceRef?.addExternalSubtitle(uri, label)
    fun addExternalAudio(uri: Uri, label: String) = serviceRef?.addExternalAudio(uri, label)
    fun saveCurrentPositionNow() = serviceRef?.saveCurrentPositionNow()
    fun stopAndReleaseSession() = serviceRef?.stopAll()
}
