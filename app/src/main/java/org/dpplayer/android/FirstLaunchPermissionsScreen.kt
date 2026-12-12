package org.dpplayer.android

import org.dpplayer.android.core.designsystem.DpBrandMark
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxIcons

/**
 * Clean MX-dark one-time First-Launch Permissions Onboarding screen.
 * Requests Media + Notifications + optional One-Time All Files Access upfront on first open
 * so users enjoy instant zero-popup Delete, Move, Copy, Rename & Recycle Bin without repeated prompts.
 */
@Composable
fun FirstLaunchPermissionsScreen(
    hasMediaAccess: Boolean,
    hasNotificationAccess: Boolean,
    hasAllFilesAccess: Boolean,
    onRequestMediaAndNotifications: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onContinue: () -> Unit,
) {
    val palette = LocalMxPalette.current
    val needsAllFiles = Build.VERSION.SDK_INT >= 30
    val needsNotif = Build.VERSION.SDK_INT >= 33
    val allGranted = hasMediaAccess && (!needsNotif || hasNotificationAccess) && (!needsAllFiles || hasAllFilesAccess)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(22.dp))
            DpBrandMark(Modifier.size(72.dp))
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Welcome to DP Player",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Grant these one-time permissions now so playback, background audio, and instant file management work smoothly without repeated popups.",
                color = palette.textSecondary,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
            )

            Spacer(Modifier.height(24.dp))

            PermissionCardRow(
                icon = MxIcons.VideoLibrary,
                title = "Videos & Audio Library",
                description = "Reads your device folders, videos, songs, and companion SRT subtitles 100% offline.",
                granted = hasMediaAccess,
                onClick = onRequestMediaAndNotifications,
            )

            if (needsAllFiles) {
                Spacer(Modifier.height(12.dp))
                PermissionCardRow(
                    icon = MxIcons.Storage,
                    title = "All Files Access (Zero-Popup CRUD)",
                    description = "Enables instant Delete, Rename, Move, Copy & 30-day Recycle Bin without Android asking every time.",
                    granted = hasAllFilesAccess,
                    onClick = onRequestAllFilesAccess,
                )
            }

            if (needsNotif) {
                Spacer(Modifier.height(12.dp))
                PermissionCardRow(
                    icon = MxIcons.Headphones,
                    title = "Playback Notifications",
                    description = "Shows play/pause/next controls in the notification shade during Background Play and Music mode.",
                    granted = hasNotificationAccess,
                    onClick = onRequestMediaAndNotifications,
                )
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = "100% Ad-free, offline-first, and zero tracking. Permissions can be changed anytime in Settings.",
                color = palette.textTertiary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(12.dp))

        val primaryLabel = when {
            !hasMediaAccess -> "Allow Media & Notifications"
            needsAllFiles && !hasAllFilesAccess -> "Allow All Files Access (One-Time)"
            else -> "Continue to DP Player"
        }

        Button(
            onClick = {
                when {
                    !hasMediaAccess -> onRequestMediaAndNotifications()
                    needsAllFiles && !hasAllFilesAccess -> onRequestAllFilesAccess()
                    else -> onContinue()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (allGranted) Color(0xFF22C55E) else palette.actionColor,
                contentColor = Color.White,
            ),
        ) {
            Text(
                text = primaryLabel,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (hasMediaAccess && !allGranted) {
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Continue without optional permissions",
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                )
            }
        }
    }
}

@Composable
private fun PermissionCardRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalMxPalette.current
    val borderColor = if (granted) Color(0x6622C55E) else palette.divider
    val statusBg = if (granted) Color(0x2822C55E) else palette.actionColor.copy(alpha = 0.22f)
    val statusColor = if (granted) Color(0xFF4ADE80) else palette.accent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(enabled = !granted, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (granted) Color(0x2422C55E) else Color(0xFF262B34)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (granted) MxIcons.Check else icon,
                contentDescription = null,
                tint = if (granted) Color(0xFF4ADE80) else palette.accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = description,
                color = palette.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(statusBg)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = if (granted) "Granted" else "Allow",
                color = statusColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
