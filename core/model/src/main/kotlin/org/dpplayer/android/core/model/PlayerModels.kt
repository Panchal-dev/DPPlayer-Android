package org.dpplayer.android.core.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class DecoderModeOption(val badge: String, val label: String, val description: String) {
    HW("HW", "HW decoder", "Hardware MediaCodec only (lowest battery)"),
    HW_PLUS("HW+", "HW+ decoder", "Hardware first, automatic FFmpeg fallback on error"),
    SW("SW", "SW decoder", "FFmpeg software decoder (H.264, HEVC 10-bit, VP9, AV1)"),
}

@Serializable
enum class ZoomMode(val label: String, val bigCenterText: String) {
    FIT("Fit to screen", "FIT TO SCREEN"),
    STRETCH("Stretch", "STRETCH"),
    CROP("Crop", "CROP"),
    ORIGINAL_100("100%", "100%"),
    CUSTOM("Custom", "CUSTOM"),
    ;

    fun nextCycle(): ZoomMode = when (this) {
        FIT -> STRETCH
        STRETCH -> CROP
        CROP -> ORIGINAL_100
        ORIGINAL_100, CUSTOM -> FIT
    }
}

@Serializable
enum class OrientationMode(val label: String) {
    AUTO("Auto (match video)"),
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait"),
    SENSOR("Follow sensor"),
    ;

    fun nextCycle(): OrientationMode = when (this) {
        AUTO -> LANDSCAPE
        LANDSCAPE -> PORTRAIT
        PORTRAIT -> SENSOR
        SENSOR -> AUTO
    }
}

@Serializable
enum class StereoMode(val label: String) {
    STEREO("Stereo"),
    MONO("Mono"),
    REVERSE("Reverse stereo"),
    LEFT_ONLY("Left only"),
    RIGHT_ONLY("Right only"),
}

@Serializable
enum class LoopMode(val label: String) {
    OFF("Loop off"),
    ONE("Loop current"),
    ALL("Loop all"),
    ;

    fun nextCycle(): LoopMode = when (this) {
        OFF -> ONE
        ONE -> ALL
        ALL -> OFF
    }
}

/**
 * Exact 15 MX Player tools in verified order (mx_22 / mx_23 / mx_30).
 * [shortRowDefault] marks the 5 tools shown on the collapsed chip bar.
 */
@Serializable
enum class PlayerAction(
    val key: String,
    val label: String,
    val shortRowDefault: Boolean = false,
) {
    NIGHT("night", "Night Mode"),
    CUSTOMISE("customise", "Customise Items"),
    SHUFFLE("shuffle", "Shuffle"),
    LOOP("loop", "Loop"),
    MUTE("mute", "Mute"),
    SLEEP("sleep", "Sleep Timer"),
    AB_REPEAT("ab", "A - B Repeat"),
    MIRROR("mirror", "Mirror Mode"),
    VFLIP("vflip", "Vertical Flip"),
    AUDIO_FX("audiofx", "Audio Effect"),
    EQUALIZER("eq", "Equalizer", shortRowDefault = true),
    SPEED("speed", "Playback Speed", shortRowDefault = true),
    SCREENSHOT("screenshot", "Screenshot", shortRowDefault = true),
    BG_PLAY("bgplay", "Background Play", shortRowDefault = true),
    ROTATE("rotate", "Screen Rotation", shortRowDefault = true),
    ;

    companion object {
        val SHORT_ROW_ORDER: List<PlayerAction> = listOf(
            EQUALIZER, SPEED, SCREENSHOT, BG_PLAY, ROTATE,
        )

        val CUSTOMISE_GRID_ORDER: List<PlayerAction> = listOf(
            ROTATE, SPEED, BG_PLAY, LOOP, MUTE, SHUFFLE,
            EQUALIZER, AUDIO_FX, SLEEP, AB_REPEAT, NIGHT, CUSTOMISE,
            SCREENSHOT, MIRROR, VFLIP,
        )

        val DEFAULT_VISIBLE_KEYS: Set<String> = entries.map { it.key }.toSet()
        val DEFAULT_ORDER_KEYS: List<String> = entries.map { it.key }

        fun fromKey(key: String): PlayerAction? = entries.firstOrNull { it.key == key }
    }
}

/** Exact 6 MX Audio Effect cards (mx_15: 3x2 grid). */
@Serializable
enum class AudioEffectCard(
    val label: String,
    val bandsDb: List<Int>,
    val bassPct: Int,
    val virtPct: Int,
) {
    ORIGINAL("Original", listOf(0, 0, 0, 0, 0), 0, 0),
    CLARITY("Clarity", listOf(-2, -1, 2, 4, 3), 0, 0),
    BASS_BOOST("Bass Boost", listOf(7, 5, 0, 0, 0), 60, 0),
    TREBLE_BOOST("Treble Boost", listOf(0, 0, 0, 4, 7), 0, 0),
    MOVIE("Movie", listOf(3, 1, -1, 2, 4), 20, 50),
    MUSIC("Music", listOf(3, 2, 0, 2, 3), 10, 0),
}

/** Per-output-device Audio Effect & Equalizer configuration. */
@Serializable
data class AudioFxConfig(
    val deviceKey: String = "speaker",
    val deviceLabel: String = "Speaker",
    val card: AudioEffectCard = AudioEffectCard.ORIGINAL,
    val eqEnabled: Boolean = false,
    val presetIndex: Int = -1, // -1 = Custom
    val bandsDb: List<Int> = listOf(0, 0, 0, 0, 0),
    val reverbIndex: Int = 0, // 0..6
    val bassBoostPct: Int = 0, // 0..100
    val virtualizerPct: Int = 0, // 0..100
) {
    companion object {
        val EQ_PRESET_NAMES = listOf(
            "Normal", "Classical", "Dance", "Flat", "Folk",
            "Heavy Metal", "Hip Hop", "Jazz", "Pop", "Rock",
        )
        val EQ_PRESET_BANDS = listOf(
            listOf(3, 0, 0, 0, 3),
            listOf(5, 3, -2, 4, 4),
            listOf(6, 0, 2, 4, 1),
            listOf(0, 0, 0, 0, 0),
            listOf(3, 0, 0, 2, -1),
            listOf(4, 1, 9, 3, 0),
            listOf(5, 3, 0, 1, 3),
            listOf(4, 2, -2, 2, 5),
            listOf(-1, 2, 5, 1, -2),
            listOf(5, 3, -1, 3, 5),
        )
        val REVERB_NAMES = listOf(
            "None", "Small Room", "Medium Room", "Large Room",
            "Medium Hall", "Large Hall", "Plate",
        )
        val DEFAULT_FREQS_HZ = listOf(60, 230, 910, 3600, 14000)
    }
}

/** Video Display color/filter parameters (Smart Enhance + Display Settings). */
@Serializable
data class VideoColorFilter(
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val hue: Float = 0f,
    val gamma: Float = 1f,
    val smartEnhance: Boolean = false,
) {
    val requiresTextureView: Boolean
        get() = smartEnhance || contrast != 1f || saturation != 1f || hue != 0f || gamma != 1f
}

/** Unified audio/subtitle track descriptor. */
@Serializable
data class TrackInfo(
    val key: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val displayName: String,
    val language: String? = null,
    val codec: String? = null,
    val isSelected: Boolean = false,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isAudio: Boolean = false,
)

@Serializable
data class ChapterMarker(
    val title: String,
    val startMs: Long,
    val endMs: Long = 0L,
)

@Serializable
data class SleepTimerState(
    val active: Boolean = false,
    val endOfVideo: Boolean = false,
    val expiresAtMs: Long = 0L,
)

/**
 * Long-press speed rules:
 *  - Quarter speed at the left endpoint, then half-speed intervals.
 *  - First-time default 2.0x; last dragged speed remembered globally across all videos & restarts
 */
object LongPressSpeedSteps {
    val ALLOWED: List<Float> = listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f)
    const val MIN = 0.25f
    const val COMPACT_AFTER_MS = 2000L
    const val MAX = 4.0f
    const val STEP = 0.5f
    const val DEFAULT = 2.0f

    fun snap(raw: Float): Float {
        if (raw < .375f) return MIN
        val snapped = (raw / STEP).roundToInt() * STEP
        return snapped.coerceIn(MIN, MAX)
    }
}
