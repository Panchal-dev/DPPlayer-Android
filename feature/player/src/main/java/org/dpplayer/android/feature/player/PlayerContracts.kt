package org.dpplayer.android.feature.player

import android.graphics.Bitmap
import android.graphics.Rect
import org.dpplayer.android.core.media.PlaybackEngineState
import org.dpplayer.android.core.media.scrub.FilmstripFrame
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.AudioFxConfig
import org.dpplayer.android.core.model.BookmarkItem
import org.dpplayer.android.core.model.OrientationMode
import org.dpplayer.android.core.model.PlaylistModel
import org.dpplayer.android.core.model.SleepTimerState
import org.dpplayer.android.core.model.VideoColorFilter
import org.dpplayer.android.core.model.ZoomMode

/** All in-player MX panels, bottom sheets, and dialogs (rendered in Block 8). */
sealed interface PlayerPanel {
    data class AudioEffect(val initialTab: Int = 0) : PlayerPanel // 0 = Audio Effect cards, 1 = Equalizer
    data object Speed : PlayerPanel
    data object AudioTrack : PlayerPanel
    data object Subtitles : PlayerPanel
    data object Decoder : PlayerPanel
    data object Zoom : PlayerPanel
    data object More : PlayerPanel
    data object CustomiseItems : PlayerPanel
    data object Queue : PlayerPanel
    data object DisplaySettings : PlayerPanel
    data object Bookmarks : PlayerPanel
    data object Chapters : PlayerPanel
    data object SleepTimer : PlayerPanel
    data object CutTrim : PlayerPanel
    data object AddToPlaylist : PlayerPanel
    data object Information : PlayerPanel
    data object NetworkStream : PlayerPanel
    data object Tutorial : PlayerPanel
}

enum class GestureHudKind {
    BRIGHTNESS,
    VOLUME,
    SEEK,
}

data class GestureHudState(
    val kind: GestureHudKind,
    val title: String,
    val subtitle: String,
    val percent: Int? = null,
)

data class DoubleTapFeedback(
    val side: Int, // -1 left, +1 right
    val totalSeconds: Int,
)

data class ScrubPreviewState(
    val active: Boolean = false,
    val filmstripExpanded: Boolean = false,
    val fraction: Float = 0f,
    val positionMs: Long = 0L,
    val thumbX: Float = 0f,
    val hasFrames: Boolean = false,
    val previewBitmap: Bitmap? = null,
    val filmstripFrames: List<FilmstripFrame> = emptyList(),
)

/**
 * Single immutable UI state for the entire Player screen (Unidirectional Data Flow / MVI).
 */
data class PlayerUiState(
    val engine: PlaybackEngineState = PlaybackEngineState(),
    val settings: AppSettings = AppSettings(),
    val audioFx: AudioFxConfig = AudioFxConfig(),
    val eqBandFreqsHz: List<Int> = AudioFxConfig.DEFAULT_FREQS_HZ,
    val eqMaxDb: Int = 15,
    val bookmarks: List<BookmarkItem> = emptyList(),
    val playlists: List<PlaylistModel> = emptyList(),
    val isFavourite: Boolean = false,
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
    val longPressSpeedValue: Float = 2.0f,
    val gestureHud: GestureHudState? = null,
    val doubleTapFeedback: DoubleTapFeedback? = null,
    val bigCenterLabel: String? = null,
    val toastMessage: String? = null,
    val showSmartEnhanceRing: Boolean = false,
    val scrub: ScrubPreviewState = ScrubPreviewState(),
    val activePanel: PlayerPanel? = null,
) {
    /** System status + navigation bars MUST appear iff controls are visible and NOT locked or in PiP. */
    val systemBarsVisible: Boolean
        get() = controlsVisible && !locked && !inPip && activePanel == null && !longPressSpeedActive && !scrub.filmstripExpanded

    /** Hybrid Surface rule: zero-copy SurfaceView by default; TextureView only when transforms/filters need it. */
    val requiresTextureView: Boolean
        get() = !settings.preferSurfaceView || mirror || verticalFlip || colorFilter.requiresTextureView

    /** Auto-PiP only for an actively playing video (never paused, never music, never background-play mode). */
    val pipEligible: Boolean
        get() = settings.autoPipEnabled &&
            !settings.backgroundPlayEnabled &&
            !engine.isMusic &&
            videoDisplayEnabled &&
            engine.durationMs >= 0L
}

/**
 * Clean Activity/Platform bridge passed into PlayerScreen so ViewModel & Composables stay Android-window agnostic.
 */
interface PlayerHostCallbacks {
    fun onClosePlayer()
    fun onEnterPip()
    fun onApplyOrientation(mode: OrientationMode, videoWidth: Int, videoHeight: Int, isMusic: Boolean)
    fun onGetBrightness(): Float
    fun onSetBrightness(value: Float)
    fun onGetVolumeFraction(): Float
    fun onSetVolumeFraction(fraction: Float): Int // returns 0..100 percent
    fun onTakeScreenshot()
    fun onPickExternalSubtitle()
    fun onPickExternalAudio()
    fun onShareCurrentItem(uri: String)
    fun onOpenSettings(section: String? = null)
    fun onVideoBoundsChanged(bounds: Rect)
    fun onPlayNetworkUrl(url: String)
}
