package org.dpplayer.android.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import org.dpplayer.android.core.model.AppThemeMode

@Composable
fun DPPlayerTheme(
    themeMode: AppThemeMode = AppThemeMode.AMOLED_BLACK,
    accentColorHex: String = "#FF9850",
    content: @Composable () -> Unit,
) {
    val palette = remember(themeMode, accentColorHex) {
        MxPalette.forTheme(themeMode, accentColorHex)
    }
    val colorScheme = remember(palette) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color(0xFF0A1929),
            secondary = palette.actionColor,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            error = palette.badgeRed,
            onError = Color.White,
        )
    }

    CompositionLocalProvider(LocalMxPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MxTypography,
            content = content,
        )
    }
}
