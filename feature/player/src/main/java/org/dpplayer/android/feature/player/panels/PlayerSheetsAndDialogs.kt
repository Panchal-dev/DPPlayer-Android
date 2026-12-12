package org.dpplayer.android.feature.player.panels

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.designsystem.MxSleekSlider
import org.dpplayer.android.core.designsystem.MxSleekRangeSlider
import org.dpplayer.android.core.designsystem.MxCheckbox
import org.dpplayer.android.core.model.DecoderModeOption
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.PlayerAction
import org.dpplayer.android.core.model.ZoomMode
import org.dpplayer.android.feature.player.PlayerHostCallbacks
import org.dpplayer.android.feature.player.PlayerPanel
import org.dpplayer.android.feature.player.PlayerUiState
import org.dpplayer.android.feature.player.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Central dispatcher rendering whichever MX PlayerPanel is currently open. */
@Composable
fun PlayerPanelHost(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
) {
    when (val panel = state.activePanel) {
        null -> Unit
        is PlayerPanel.AudioEffect -> AudioEffectAndEqSidePanel(panel.initialTab, state, viewModel)
        PlayerPanel.AudioTrack -> AudioTrackSidePanel(state, viewModel, host)
        PlayerPanel.Subtitles -> SubtitlesSidePanel(state, viewModel, host)
        PlayerPanel.More -> MoreSidePanel(state, viewModel, host)
        PlayerPanel.Queue -> QueueSidePanel(state, viewModel)
        PlayerPanel.DisplaySettings -> DisplaySettingsSidePanel(state, viewModel, host)
        PlayerPanel.Bookmarks -> BookmarksSidePanel(state, viewModel)
        PlayerPanel.Chapters -> ChaptersSidePanel(state, viewModel)
        PlayerPanel.Speed -> SpeedBottomSheet(state, viewModel)
        PlayerPanel.Decoder -> DecoderSelectionDialog(state, viewModel)
        PlayerPanel.Zoom -> VideoZoomDialog(state, viewModel)
        PlayerPanel.CustomiseItems -> CustomiseItemsLiveDialog(state, viewModel)
        PlayerPanel.SleepTimer -> SleepTimerDialog(state, viewModel)
        PlayerPanel.CutTrim -> PlayerCutTrimDialog(state, viewModel)
        PlayerPanel.AddToPlaylist -> PlayerAddToPlaylistDialog(state, viewModel)
        PlayerPanel.Information -> MediaInfoDialog(state, viewModel)
        PlayerPanel.NetworkStream -> QuickNetworkStreamDialog(viewModel, host)
        PlayerPanel.Tutorial -> GesturesTutorialDialog(viewModel)
    }
}

// ============================================================================
// 1. MX SPEED BOTTOM SHEET (mx_21)
// ============================================================================

@Composable
private fun SpeedBottomSheet(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
) {
    val palette = LocalMxPalette.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var speed by remember(state.engine.speed) { mutableFloatStateOf(state.engine.speed.coerceIn(0.25f, 4.0f)) }
    var showExactInput by remember { mutableStateOf(false) }

    fun applySpeed(v: Float) {
        val clean = ((v * 100f).roundToInt() / 100f).coerceIn(0.25f, 4.0f)
        speed = clean
        viewModel.setPlaybackSpeed(clean)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x28000000))
            .clickable(onClick = viewModel::closePanel),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(if (isLandscape) 0.78f else 1f)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(palette.sheetBg)
                .clickable(enabled = true, onClick = {})
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            // Top row: (-)  [ 1.00x ✎ ]  (+)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                HoldRepeatStepButton(symbol = "\u2212") { applySpeed(speed - 0.05f) }
                Spacer(Modifier.width(18.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E1E1E))
                        .clickable { showExactInput = true }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = MediaFormatters.formatSpeedDetailed(speed),
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(MxIcons.Customise, contentDescription = "Type speed", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(18.dp))
                HoldRepeatStepButton(symbol = "+") { applySpeed(speed + 0.05f) }
            }

            Spacer(Modifier.height(10.dp))

            // Slider 0.25x .. 4.0x + Reset button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    MxSleekSlider(
                        value = speed,
                        onValueChange = { applySpeed(((it * 20f).roundToInt()) / 20f) },
                        valueRange = 0.25f..4.0f,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        listOf("0.25x", "1.0x", "2.0x", "3.0x", "4.0x").forEach { lbl ->
                            Text(text = lbl, color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                IconButton(onClick = { applySpeed(1.0f) }) {
                    Icon(MxIcons.Refresh, contentDescription = "Reset speed to 1.0x", tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }
        }
    }

    if (showExactInput) {
        var typed by remember { mutableStateOf(String.format(Locale.US, "%.2f", speed)) }
        AlertDialog(
            onDismissRequest = { showExactInput = false },
            containerColor = palette.dialogBg,
            title = { Text("Playback Speed (0.25 - 4.0)", color = Color.White, fontSize = 17.sp) },
            text = {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            },
            dismissButton = { TextButton(onClick = { showExactInput = false }) { Text("CANCEL") } },
            confirmButton = {
                TextButton(onClick = {
                    typed.toFloatOrNull()?.let { applySpeed(it) }
                    showExactInput = false
                }) { Text("OK", color = palette.accent) }
            },
        )
    }
}

@Composable
private fun HoldRepeatStepButton(symbol: String, onStep: () -> Unit) {
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color(0x33FFFFFF))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onStep()
                    val job = scope.launch {
                        delay(420L)
                        while (true) {
                            onStep()
                            delay(110L)
                        }
                    }
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.none { it.pressed }) {
                            job.cancel()
                            break
                        }
                    }
                    down.consume()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = symbol, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

// ============================================================================
// 2. CENTERED MX DIALOGS (Decoder, Zoom, Customise Items, Sleep, Cut, Playlist, Info, Stream, Tutorial)
// ============================================================================

@Composable
private fun MxCenterDialogContainer(
    title: String,
    widthFractionLandscape: Float = 0.56f,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalMxPalette.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isLandscape) widthFractionLandscape else 0.88f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xCC1E2026))
                .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(14.dp))
                .clickable(enabled = true, onClick = {})
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 18.dp),
        ) {
            Text(text = title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun DecoderSelectionDialog(state: PlayerUiState, viewModel: PlayerViewModel) {
    val palette = LocalMxPalette.current
    val active = if (state.engine.isNetworkStream) state.settings.networkDecoder else state.settings.localDecoder

    MxCenterDialogContainer(title = "Select decoder", onDismiss = viewModel::closePanel) {
        DecoderModeOption.entries.forEach { opt ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.selectDecoder(opt) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = active == opt,
                    onClick = { viewModel.selectDecoder(opt) },
                    colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.textSecondary),
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(opt.label, color = Color.White, fontSize = 16.sp)
                    Text(opt.description, color = palette.textSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun VideoZoomDialog(state: PlayerUiState, viewModel: PlayerViewModel) {
    val palette = LocalMxPalette.current
    MxCenterDialogContainer(title = "Video zoom", onDismiss = viewModel::closePanel) {
        ZoomMode.entries.forEach { mode ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        viewModel.setZoomMode(mode, announce = true)
                        viewModel.closePanel()
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = state.zoomMode == mode,
                    onClick = {
                        viewModel.setZoomMode(mode, announce = true)
                        viewModel.closePanel()
                    },
                    colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.textSecondary),
                )
                Spacer(Modifier.width(8.dp))
                Text(mode.label, color = Color.White, fontSize = 16.sp)
            }
        }
    }
}

/** Exact MX Customise Items 2-column live checkbox panel (mx_28, mx_30). Controls stay visible behind for live preview! */
@Composable
private fun CustomiseItemsLiveDialog(state: PlayerUiState, viewModel: PlayerViewModel) {
    val palette = LocalMxPalette.current
    MxCenterDialogContainer(
        title = "Shortcuts",
        widthFractionLandscape = 0.64f,
        onDismiss = viewModel::closePanel,
    ) {
        PlayerAction.CUSTOMISE_GRID_ORDER.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth()) {
                pair.forEach { action ->
                    val checked = action.key in state.settings.visibleShortcuts
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.toggleShortcutVisibility(action, !checked) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MxCheckbox(
                            checked = checked,
                            onCheckedChange = { viewModel.toggleShortcutVisibility(action, it) },
                        )
                        Text(text = action.label, color = Color.White, fontSize = 13.5.sp, maxLines = 2)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Changes update the player chip bar immediately.",
            color = palette.textSecondary,
            fontSize = 11.5.sp,
        )
    }
}

@Composable
private fun SleepTimerDialog(state: PlayerUiState, viewModel: PlayerViewModel) {
    val palette = LocalMxPalette.current
    var showCustom by remember { mutableStateOf(false) }
    var customMinutes by remember { mutableStateOf("") }

    MxCenterDialogContainer(title = "Sleep Timer", onDismiss = viewModel::closePanel) {
        listOf(15, 30, 45, 60, 90).forEach { mins ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.setSleepTimer(mins, endOfVideo = false) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = false,
                    onClick = { viewModel.setSleepTimer(mins, endOfVideo = false) },
                    colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.textSecondary),
                )
                Text("$mins minutes", color = Color.White, fontSize = 15.sp)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.setSleepTimer(0, endOfVideo = true) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = state.sleepTimer.endOfVideo,
                onClick = { viewModel.setSleepTimer(0, endOfVideo = true) },
                colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.textSecondary),
            )
            Text("End of current video", color = Color.White, fontSize = 15.sp)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showCustom = !showCustom }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = showCustom,
                onClick = { showCustom = !showCustom },
                colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.textSecondary),
            )
            Text("Custom minutes", color = Color.White, fontSize = 15.sp)
        }
        if (showCustom) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
                OutlinedTextField(
                    value = customMinutes,
                    onValueChange = { customMinutes = it.filter(Char::isDigit) },
                    placeholder = { Text("Minutes") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        customMinutes.toIntOrNull()?.takeIf { it > 0 }?.let { viewModel.setSleepTimer(it, false) }
                    },
                ) { Text("SET", color = palette.accent, fontWeight = FontWeight.Bold) }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.setSleepTimer(0, endOfVideo = false) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = !state.sleepTimer.active,
                onClick = { viewModel.setSleepTimer(0, endOfVideo = false) },
                colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.textSecondary),
            )
            Text("Off", color = Color.White, fontSize = 15.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerCutTrimDialog(state: PlayerUiState, viewModel: PlayerViewModel) {
    val palette = LocalMxPalette.current
    val durMs = state.engine.durationMs
    if (durMs <= 2_000L) {
        MxCenterDialogContainer(title = "Cut", onDismiss = viewModel::closePanel) {
            Text("Cannot trim this item because duration is unavailable.", color = palette.textSecondary, fontSize = 14.sp)
            TextButton(onClick = viewModel::closePanel, modifier = Modifier.align(Alignment.End)) {
                Text("OK", color = palette.accent)
            }
        }
        return
    }
    val maxSec = durMs / 1000f
    var range by remember(state.engine.currentUri) { mutableStateOf(0f..maxSec) }

    MxCenterDialogContainer(title = "Cut Video", onDismiss = viewModel::closePanel) {
        Text(
            text = "Saved to Movies/My Cropped and Trimmed Videos",
            color = palette.textSecondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))
        MxSleekRangeSlider(
            value = range,
            onValueChange = { range = it },
            valueRange = 0f..maxSec,
            minGap = 1f,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Start: ${MediaFormatters.formatTime((range.start * 1000).toLong())}", color = Color.White, fontSize = 13.sp)
            Text("End: ${MediaFormatters.formatTime((range.endInclusive * 1000).toLong())}", color = Color.White, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = viewModel::closePanel) { Text("CANCEL", color = palette.textSecondary) }
            TextButton(onClick = {
                viewModel.startCutTrim((range.start * 1000L).toLong(), (range.endInclusive * 1000L).toLong())
            }) { Text("SAVE", color = palette.accent, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun PlayerAddToPlaylistDialog(state: PlayerUiState, viewModel: PlayerViewModel) {
    val palette = LocalMxPalette.current
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    MxCenterDialogContainer(title = if (creating) "New Playlist" else "Add To Playlist", onDismiss = viewModel::closePanel) {
        if (creating) {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                placeholder = { Text("Playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { creating = false }) { Text("BACK", color = palette.textSecondary) }
                TextButton(
                    onClick = { viewModel.createPlaylistAndAddCurrent(newName) },
                    enabled = newName.isNotBlank(),
                ) { Text("CREATE", color = palette.accent, fontWeight = FontWeight.Bold) }
            }
        } else {
            state.playlists.forEach { pl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.addCurrentToPlaylist(pl.id, pl.name) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (pl.isSystemFavourites) MxIcons.FavoriteFilled else MxIcons.PlaylistAdd,
                        contentDescription = null,
                        tint = if (pl.isSystemFavourites) palette.badgeRed else palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(pl.name, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("${pl.itemCount}", color = palette.textSecondary, fontSize = 13.sp)
                }
            }
            HorizontalDivider(color = palette.divider, modifier = Modifier.padding(vertical = 6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { creating = true }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(MxIcons.Add, contentDescription = null, tint = palette.accent)
                Spacer(Modifier.width(12.dp))
                Text("+ New playlist", color = palette.accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun MediaInfoDialog(state: PlayerUiState, viewModel: PlayerViewModel) {
    val palette = LocalMxPalette.current
    val p = state.engine.mediaProperties
    MxCenterDialogContainer(title = "Information", onDismiss = viewModel::closePanel) {
        if (p == null) {
            Text("No media loaded", color = palette.textSecondary)
        } else {
            InfoEntry("Title", p.title)
            InfoEntry("Path", p.path)
            if (p.sizeBytes > 0L) InfoEntry("Size", MediaFormatters.formatSize(p.sizeBytes))
            if (p.durationMs > 0L) InfoEntry("Duration", MediaFormatters.formatTime(p.durationMs))
            if (p.width > 0 && p.height > 0) InfoEntry("Resolution", "${p.width} x ${p.height}")
            if (p.videoCodec.isNotBlank()) InfoEntry("Video codec", p.videoCodec)
            if (p.frameRate > 0f) InfoEntry("Frame rate", String.format(Locale.US, "%.2f fps", p.frameRate))
            if (p.bitrateBps > 0) InfoEntry("Bitrate", MediaFormatters.formatBitrate(p.bitrateBps))
            if (p.audioCodec.isNotBlank()) InfoEntry("Audio codec", p.audioCodec)
            if (p.sampleRateHz > 0) InfoEntry("Sample rate", "${p.sampleRateHz / 1000.0} kHz")
        }
        TextButton(onClick = viewModel::closePanel, modifier = Modifier.align(Alignment.End)) {
            Text("OK", color = palette.accent, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun InfoEntry(label: String, value: String) {
    val palette = LocalMxPalette.current
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(label, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(value, color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun QuickNetworkStreamDialog(viewModel: PlayerViewModel, host: PlayerHostCallbacks) {
    val palette = LocalMxPalette.current
    var url by remember { mutableStateOf("") }
    MxCenterDialogContainer(title = "Network Stream", onDismiss = viewModel::closePanel) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            placeholder = { Text("https://... or YouTube URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = viewModel::closePanel) { Text("CANCEL", color = palette.textSecondary) }
            TextButton(
                onClick = {
                    val clean = url.trim()
                    viewModel.closePanel()
                    if (clean.isNotEmpty()) host.onPlayNetworkUrl(clean)
                },
                enabled = url.isNotBlank(),
            ) { Text("PLAY", color = palette.accent, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun GesturesTutorialDialog(viewModel: PlayerViewModel) {
    val palette = LocalMxPalette.current
    val tips = listOf(
        "Single tap: Show / hide controls together with status & navigation bars",
        "Double tap left / right: Seek -10s / +10s (keep tapping to chain 20s, 30s...)",
        "Double tap center: Play / Pause",
        "Swipe left half up / down: Brightness",
        "Swipe right half up / down: Volume",
        "Swipe horizontally: Precision seek",
        "Pinch with two fingers: Custom zoom",
        "Drag seekbar: Floating thumbnail preview; swipe UP on seekbar for YouTube-style Filmstrip",
        "Long press (0.4s): Fast speed (0.25x to 4.0x, remembered globally across all videos)",
    )
    MxCenterDialogContainer(title = "Player Gestures", onDismiss = viewModel::closePanel) {
        tips.forEach { tip ->
            Text(
                text = "\u2022  $tip",
                color = Color.White,
                fontSize = 13.5.sp,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        TextButton(onClick = viewModel::closePanel, modifier = Modifier.align(Alignment.End)) {
            Text("GOT IT", color = palette.accent, fontWeight = FontWeight.Bold)
        }
    }
}
