package org.dpplayer.android.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SortOrder(val label: String) {
    NAME("Name"),
    DATE("Date"),
    SIZE("Size"),
    DURATION("Duration"),
    LAST_PLAYED("Last played"),
}

@Serializable
enum class DensityPreset(val label: String, val folderRowDp: Int, val historyScale: Float) {
    SMALL("Small", 54, 0.82f),
    MEDIUM("Medium (Default)", 62, 1.0f),
    LARGE("Large", 78, 1.32f),
    CUSTOM("Custom", 62, 1.0f),
}

@Serializable
enum class SubtitleSizePreset(val label: String, val fraction: Float) {
    SMALL("Small", 0.045f),
    MEDIUM("Medium", 0.060f),
    LARGE("Large", 0.075f),
    EXTRA_LARGE("Extra Large", 0.092f),
    CUSTOM("Custom", 0.060f),
}

@Serializable
enum class SeekPreviewSize(val label: String, val widthDp: Int) {
    SMALL("Small", 120),
    MEDIUM("Medium", 160),
    LARGE("Large", 204),
}

@Serializable
enum class SubtitleAlignment(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right"),
}

@Serializable
enum class SubtitleFontFamily(val label: String) {
    DEFAULT("Default"),
    SANS_SERIF("Sans Serif"),
    SERIF("Serif"),
    MONOSPACE("Monospace"),
    BOLD_SANS("Bold Sans"),
}

@Serializable
enum class AppThemeMode(val label: String) {
    AMOLED_BLACK("AMOLED Pure Black"),
    DARK_NAVY("Dark Slate Navy"),
    CHARCOAL("Dark Charcoal"),
}

/**
 * Complete, 100% dynamic, English-only settings model for DP Player v3.0.
 * Stored in Jetpack DataStore and observed reactively via Flow<AppSettings>.
 * Every property applies live without app restart.
 */
@Serializable
data class AppSettings(
    val controlLayout: Map<String, ControlPlacement> = emptyMap(),
    // --- 1. List & Library ---
    val sortOrder: SortOrder = SortOrder.NAME,
    val sortAscending: Boolean = true,
    val viewAllVideos: Boolean = false,
    val gridView: Boolean = false,
    val gridColumns: Int = 2,
    val folderDensity: DensityPreset = DensityPreset.MEDIUM,
    val folderCustomHeightDp: Int = 62,
    val showFolderSize: Boolean = false, // MX default: hidden ("N videos" only)
    val historyDensity: DensityPreset = DensityPreset.MEDIUM,
    val historyCustomScalePct: Int = 100,
    val showThumbnails: Boolean = true,
    val showHistoryStrip: Boolean = true,
    val showSrtBadge: Boolean = true,
    val hideFileExtensions: Boolean = false,
    val newBadgeDays: Int = 7,
    val showHiddenFolders: Boolean = false,
    val hideShortVideosSec: Int = 0,
    val enableRecycleBin: Boolean = true,
    val recycleBinDays: Int = 30,
    val hiddenFolderIds: Set<String> = emptySet(),
    val lastTabIndex: Int = 0,

    // --- 2. Player & Chrome ---
    val orientation: OrientationMode = OrientationMode.AUTO,
    val defaultZoom: ZoomMode = ZoomMode.FIT,
    val keepScreenOn: Boolean = true,
    val controlsTimeoutSec: Int = 3,
    val showRemainingTime: Boolean = true,
    val resumePlayback: Boolean = true,
    val autoPlayNext: Boolean = true,
    val showQuickChips: Boolean = true,
    val visibleShortcuts: Set<String> = PlayerAction.DEFAULT_VISIBLE_KEYS,
    val shortcutOrder: List<String> = PlayerAction.DEFAULT_ORDER_KEYS,
    val showSmartEnhanceIcon: Boolean = true,
    val showDecoderBadge: Boolean = true,
    val seekbarThicknessDp: Float = 2.0f,
    val seekbarThumbDp: Float = 12.0f,
    val lockLongPressToUnlock: Boolean = false,
    val fxBadgeSeen: Boolean = false,

    // --- 3. Gestures & Scrubbing ---
    val enableDoubleTap: Boolean = true,
    val seekStepSec: Int = 10,
    val enableBrightnessGesture: Boolean = true,
    val enableVolumeGesture: Boolean = true,
    val enableSeekGesture: Boolean = true,
    val enablePinchZoom: Boolean = true,
    val edgeGuardDp: Int = 24,
    val gestureSensitivity: Float = 1.0f,
    val hapticFeedback: Boolean = true,
    val enableSeekPreview: Boolean = true,
    val seekPreviewSize: SeekPreviewSize = SeekPreviewSize.MEDIUM,
    val seekPreviewPrefetch: Boolean = false,
    val enableSwipeUpFilmstrip: Boolean = true,

    // --- 4. Long-Press Speed (0.25x..4.0x step 0.5, global memory) ---
    val longPressSpeedEnabled: Boolean = true,
    val rememberedLongPressSpeed: Float = LongPressSpeedSteps.DEFAULT,
    val longPressHoldDelayMs: Long = 400L,
    val longPressDragEnabled: Boolean = true,
    val longPressRevertOnRelease: Boolean = true,

    // --- 5. Picture-in-Picture & Background ---
    val autoPipEnabled: Boolean = true,
    val backEntersPip: Boolean = false,
    val showPipControls: Boolean = true,
    val keepAudioWhenPipCloses: Boolean = false,
    val pauseOnScreenOff: Boolean = true,
    val backgroundPlayEnabled: Boolean = false,

    // --- 6. Decoder & Performance ---
    val localDecoder: DecoderModeOption = DecoderModeOption.HW_PLUS,
    val networkDecoder: DecoderModeOption = DecoderModeOption.HW_PLUS,
    val swAudioDecoderFirst: Boolean = true,
    val enableHw4k: Boolean = true,
    val preferSurfaceView: Boolean = true,
    val bufferSizeSec: Int = 20,
    val networkTimeoutSec: Int = 20,

    // --- 7. Audio ---
    val pauseOnHeadphoneUnplug: Boolean = true,
    val volumeBoostMb: Int = 0, // 0..1500 mB (up to +15 dB loudness boost)
    val pitchCorrectionOnSpeed: Boolean = true,
    val stereoMode: StereoMode = StereoMode.STEREO,
    val avSyncEnabled: Boolean = true,
    val smartEnhanceEnabled: Boolean = false,
    val defaultAudioLanguage: String = "en",

    // --- 8. Subtitles (Full MX Subtitle & Customization Suite) ---
    val autoShowSubtitles: Boolean = true,
    val subtitleSizePreset: SubtitleSizePreset = SubtitleSizePreset.MEDIUM,
    val subtitleCustomFraction: Float = 0.060f,
    val subtitleTextSizeSp: Int = 22,
    val subtitleTextColorHex: String = "#FFFFFF",
    val subtitleOutlineEnabled: Boolean = true,
    val subtitleBackgroundBox: Boolean = false,
    val subtitleBackgroundColorHex: String = "#99000000",
    val subtitleBottomMarginPct: Int = 8,
    val subtitleDefaultLanguage: String = "en",
    val subtitleAlignment: SubtitleAlignment = SubtitleAlignment.CENTER,
    val subtitleFitToVideo: Boolean = true,
    val subtitleFontFamily: SubtitleFontFamily = SubtitleFontFamily.DEFAULT,
    val subtitleBold: Boolean = false,
    val subtitlePanelEnabled: Boolean = false,
    val subtitleSyncOffsetMs: Long = 0L,
    val subtitleSpeedPercent: Float = 100.0f,
    val subtitleImproveStroke: Boolean = true,
    val subtitleShadow: Boolean = true,
    val subtitleFadeOut: Boolean = true,
    val subtitleImproveSsa: Boolean = false,
    val subtitleComplexScripts: Boolean = true,
    val subtitleIgnoreSsaFont: Boolean = false,
    val subtitleIgnoreBrokenSsaFont: Boolean = false,

    // --- 9. Network & YouTube ---
    val youtubeDefaultQuality: Int = 720, // 0 = best, -1 = audio only, else height (1080/720/480/360)

    // --- 10. Privacy & Appearance & Development ---
    val themeMode: AppThemeMode = AppThemeMode.AMOLED_BLACK,
    val accentColorHex: String = "#FF9850",
    val privacyBiometricEnabled: Boolean = true,
    val privacyHideFromRecents: Boolean = true,
    val debugLogsEnabled: Boolean = false,
    val permissionsOnboardingDone: Boolean = false,
) {
    fun effectiveFolderRowDp(): Int = when (folderDensity) {
        DensityPreset.CUSTOM -> folderCustomHeightDp.coerceIn(44, 104)
        else -> folderDensity.folderRowDp
    }

    fun effectiveHistoryScale(): Float = when (historyDensity) {
        DensityPreset.CUSTOM -> historyCustomScalePct.coerceIn(60, 150) / 100f
        else -> historyDensity.historyScale
    }

    fun effectiveSubtitleFraction(): Float = when (subtitleSizePreset) {
        SubtitleSizePreset.CUSTOM -> subtitleCustomFraction.coerceIn(0.03f, 0.14f)
        else -> subtitleSizePreset.fraction
    }

    fun orderedVisibleActions(expanded: Boolean): List<PlayerAction> {
        val ordered = shortcutOrder.mapNotNull { PlayerAction.fromKey(it) } +
            PlayerAction.entries.filter { it.key !in shortcutOrder }
        val filtered = ordered.filter { it.key in visibleShortcuts }
        return if (expanded) filtered
        else PlayerAction.SHORT_ROW_ORDER.filter { it.key in visibleShortcuts }
    }
}

@Serializable
data class VideoPreferences(
    val zoom: ZoomMode? = null,
    val scale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val mirror: Boolean = false,
    val flip: Boolean = false,
    val night: Boolean = false,
    val colors: VideoColorFilter = VideoColorFilter(),
    val orientation: OrientationMode? = null,
)

@Serializable
data class ControlPlacement(
    val x: Float, val y: Float, val scale: Float = 1f,
    val opacity: Float = 1f, val enabled: Boolean = true,
) {
    fun bounded() = copy(
        x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f),
        scale = scale.coerceIn(.65f, 1.8f), opacity = opacity.coerceIn(.15f, 1f),
    )
}

enum class PlayerControl(val label: String, val x: Float, val y: Float, val width: Int = 48) {
    BACK("Back", 0f, 0f), ENHANCE("Enhance", .43f, 0f), AUDIO("Audio", .57f, 0f),
    SUBTITLES("Subtitles", .71f, 0f), DECODER("Decoder", .85f, 0f, 58), MORE("More", 1f, 0f),
    LOCK("Lock", 0f, 1f), PREVIOUS("Previous", .23f, 1f), PLAY("Play / pause", .42f, 1f, 52),
    NEXT("Next", .61f, 1f), ZOOM("Screen size", .82f, 1f), PIP("PiP", 1f, 1f),
    SPEED("Speed", .18f, .25f), HOLD("Hold speed", .5f, .26f, 112),
    EQUALIZER("Equalizer", 0f, .25f), SCREENSHOT("Screenshot", .82f, .25f),
    BG_PLAY("Background", .98f, .25f), ROTATE("Rotate", .7f, .25f);

    val initial get() = ControlPlacement(x, y)
}
