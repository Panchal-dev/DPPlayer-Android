package org.dpplayer.android.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import org.dpplayer.android.core.model.AppThemeMode

/**
 * Exact MX Player color tokens verified from reference screenshots (mx_01..37 + feedback_1..6).
 */
@Immutable
data class MxPalette(
    val background: Color = Color(0xFF000000),
    val surface: Color = Color(0xFF141414),
    val surfaceVariant: Color = Color(0xFF1C1C1E),
    val cardBg: Color = Color(0xFF1B2028),
    val dialogBg: Color = Color(0xFF2B2B2B),
    val sheetBg: Color = Color(0xEE2E2E2E),
    val toastBg: Color = Color(0xF23A3A3A),
    val textPrimary: Color = Color(0xFFFFFFFF),
    val textSecondary: Color = Color(0xFFB3B3B3),
    val textTertiary: Color = Color(0xFF7A828E),
    val accent: Color = Color(0xFFFF9850),
    val accentText: Color = Color(0xFFFFB775),
    val actionColor: Color = Color(0xFFD34232),
    val folderGrey: Color = Color(0xFF9AA4B2),
    val folderTileDark: Color = Color(0xFF3A4350),
    val badgeRed: Color = Color(0xFFF43F5E),
    val srtGreen: Color = Color(0xFF2E7D32),
    val chipBg: Color = Color(0x8C141414),
    val chipActiveBg: Color = Color(0xFFFFAE68),
    val chipActiveIcon: Color = Color(0xFF2D1116),
    val selectedCardFill: Color = Color(0xFF50202B),
    val selectedCardBorder: Color = Color(0xFFD34232),
    val unselectedCardBorder: Color = Color(0xFF56353B),
    val speedPillBg: Color = Color(0xD9141414),
    val divider: Color = Color(0x26FFFFFF),
) {
    val topScrimBrush: Brush
        get() = Brush.verticalGradient(
            0.0f to Color(0x8A000000),
            0.55f to Color(0x38000000),
            1.0f to Color.Transparent,
        )

    val bottomScrimBrush: Brush
        get() = Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.45f to Color(0x3A000000),
            1.0f to Color(0x90000000),
        )

    val sidePanelBrush: Brush
        get() = Brush.horizontalGradient(
            0.0f to Color(0x40000000),
            0.25f to Color(0xB8000000),
            1.0f to Color(0xEB000000),
        )

    companion object {
        fun parseHex(hex: String, fallback: Color = Color(0xFFFF9850)): Color = try {
            val cleaned = hex.trim().removePrefix("#")
            val parsed = when (cleaned.length) {
                6 -> 0xFF000000L or cleaned.toLong(16)
                8 -> cleaned.toLong(16)
                else -> return fallback
            }
            Color(parsed)
        } catch (_: Throwable) {
            fallback
        }

        fun forTheme(mode: AppThemeMode, accentHex: String): MxPalette {
            val accent = parseHex(accentHex)
            return when (mode) {
                AppThemeMode.AMOLED_BLACK -> MxPalette(
                    background = Color(0xFF000000),
                    surface = Color(0xFF121214),
                    accent = accent,
                    accentText = accent.copy(alpha = 0.92f),
                )
                AppThemeMode.DARK_NAVY -> MxPalette(
                    background = Color(0xFF0D1117),
                    surface = Color(0xFF161B22),
                    cardBg = Color(0xFF1B2028),
                    accent = accent,
                    accentText = accent,
                )
                AppThemeMode.CHARCOAL -> MxPalette(
                    background = Color(0xFF121212),
                    surface = Color(0xFF1E1E1E),
                    cardBg = Color(0xFF252528),
                    accent = accent,
                    accentText = accent,
                )
            }
        }
    }
}

val LocalMxPalette = staticCompositionLocalOf { MxPalette() }
