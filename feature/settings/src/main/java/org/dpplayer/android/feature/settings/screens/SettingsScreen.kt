package org.dpplayer.android.feature.settings.screens

import org.dpplayer.android.core.designsystem.DpBrandMark
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxCheckbox
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.designsystem.MxSleekSlider
import org.dpplayer.android.core.designsystem.MxPalette
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.AppThemeMode
import org.dpplayer.android.core.model.DecoderModeOption
import org.dpplayer.android.core.model.DensityPreset
import org.dpplayer.android.core.model.LongPressSpeedSteps
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.OrientationMode
import org.dpplayer.android.core.model.PlayerAction
import org.dpplayer.android.core.model.SeekPreviewSize
import org.dpplayer.android.core.model.SortOrder
import org.dpplayer.android.core.model.StereoMode
import org.dpplayer.android.core.model.SubtitleSizePreset
import org.dpplayer.android.core.model.ZoomMode
import org.dpplayer.android.feature.settings.SettingsEvent
import org.dpplayer.android.feature.settings.SettingsNavigator
import org.dpplayer.android.feature.settings.SettingsSearchIndex
import org.dpplayer.android.feature.settings.SettingsViewModel
import org.dpplayer.android.feature.settings.ShortcutOrderHelper
import kotlin.math.roundToInt

/**
 * Full English-only, 100% dynamic, searchable MX-style Settings screen.
 * Every toggle, slider, density preset, accent color, and shortcut order updates live across the app.
 */
@Composable
fun SettingsScreen(
    initialSection: String = SettingsSearchIndex.SEC_ROOT,
    viewModel: SettingsViewModel,
    navigator: SettingsNavigator,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalMxPalette.current
    val context = LocalContext.current
    var currentSection by androidx.compose.runtime.saveable.rememberSaveable(initialSection) { mutableStateOf(initialSection.ifBlank { SettingsSearchIndex.SEC_ROOT }) }
    var editingControls by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (editingControls) {
        ControlEditor(state.settings, onCancel = { editingControls = false }) { layout ->
            viewModel.updateSettings { it.copy(controlLayout = layout) }
            editingControls = false
        }
        return
    }
    var confirmResetAll by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is SettingsEvent.Toast -> Toast.makeText(context, ev.message, Toast.LENGTH_SHORT).show()
                is SettingsEvent.ReadyToExportBackup -> navigator.onExportSettingsJson(ev.json)
                is SettingsEvent.ReadyToExportErrorLogs -> navigator.onExportErrorLogs(ev.report)
            }
        }
    }

    fun handleBack() {
        if (currentSection != SettingsSearchIndex.SEC_ROOT) {
            currentSection = SettingsSearchIndex.SEC_ROOT
        } else {
            onBack()
        }
    }

    androidx.activity.compose.BackHandler(enabled = !editingControls && currentSection != SettingsSearchIndex.SEC_ROOT) {
        handleBack()
    }

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.background)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = ::handleBack) {
                        Icon(MxIcons.Back, contentDescription = "Back", tint = Color.White)
                    }
                    Text(
                        text = SettingsSearchIndex.sectionTitle(currentSection),
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp),
                    )
                    if (currentSection == SettingsSearchIndex.SEC_SHORTCUTS) {
                        TextButton(onClick = viewModel::resetShortcutDefaults) {
                            Text("Reset", color = palette.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Searchable preferences input on root Settings screen (mx_35)
                if (currentSection == SettingsSearchIndex.SEC_ROOT) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceVariant)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MxIcons.Search, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::updateSearchQuery,
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (state.searchQuery.isEmpty()) {
                                    Text("Search settings...", color = palette.textSecondary, fontSize = 15.sp)
                                }
                                inner()
                            },
                        )
                        if (state.searchQuery.isNotEmpty()) {
                            Icon(
                                MxIcons.Close,
                                contentDescription = "Clear",
                                tint = palette.textSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { viewModel.updateSearchQuery("") },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        val s = state.settings
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 6.dp),
        ) {
            if (currentSection == SettingsSearchIndex.SEC_ROOT && state.searchQuery.isNotBlank()) {
                if (state.searchHits.isEmpty()) {
                    item {
                        Text(
                            text = "No matching setting found",
                            color = palette.textSecondary,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                } else {
                    items(state.searchHits, key = { "${it.sectionId}_${it.title}" }) { hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateSearchQuery("")
                                    currentSection = hit.sectionId
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        ) {
                            Text(hit.title, color = Color.White, fontSize = 15.sp)
                            Text(hit.sectionLabel, color = palette.accent, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                when (currentSection) {
                    SettingsSearchIndex.SEC_ROOT -> {
                        // Library tools moved cleanly out of Home into Settings Root
                        item { SectionHeader("Library & Tools") }
                        item {
                            RootCategoryRow(MxIcons.PlaylistAdd, "My Playlists", "${state.playlistsCount} list(s)") {
                                navigator.onOpenPlaylists(openFavourites = false)
                            }
                        }
                        item {
                            RootCategoryRow(MxIcons.FavoriteBorder, "Favourites", "Quick access to favourite videos") {
                                navigator.onOpenPlaylists(openFavourites = true)
                            }
                        }
                        item {
                            RootCategoryRow(MxIcons.Privacy, "Private Folder", "PIN & Biometric protected vault") {
                                navigator.onOpenPrivacyVault()
                            }
                        }
                        item {
                            RootCategoryRow(
                                MxIcons.RecycleBin,
                                "Recycle Bin",
                                if (state.recycleBinCount == 0) "Empty" else "${state.recycleBinCount} item(s) · ${s.recycleBinDays}-day retention",
                            ) {
                                navigator.onOpenRecycleBin()
                            }
                        }

                        // Exact MX Settings Categories (English only — no Language switcher)
                        item { SectionHeader("Preferences") }
                        item { RootCategoryRow(MxIcons.List, "List", "Folder & history sizes, sort, SRT badge, Recycle Bin") { currentSection = SettingsSearchIndex.SEC_LIST } }
                        item { RootCategoryRow(MxIcons.Play, "Player", "Orientation, zoom, seekbar, PiP, shortcuts") { currentSection = SettingsSearchIndex.SEC_PLAYER } }
                        item { RootCategoryRow(MxIcons.Speed, "Gestures & Scrubbing", "Double tap, edge guard, filmstrip, long-press speed") { currentSection = SettingsSearchIndex.SEC_GESTURES } }
                        item { RootCategoryRow(MxIcons.DecoderChip, "Decoder", "HW / HW+ / SW local & network, FFmpeg audio") { currentSection = SettingsSearchIndex.SEC_DECODER } }
                        item { RootCategoryRow(MxIcons.MusicNote, "Audio", "Background play, volume boost, stereo, pitch") { currentSection = SettingsSearchIndex.SEC_AUDIO } }
                        item { RootCategoryRow(MxIcons.Subtitles, "Subtitle", "Size, colour, outline, background box, margin") { currentSection = SettingsSearchIndex.SEC_SUBTITLE } }
                        item { RootCategoryRow(MxIcons.Info, "General & Appearance", "Theme, accent, YouTube quality, backup/restore") { currentSection = SettingsSearchIndex.SEC_GENERAL } }
                        item { RootCategoryRow(MxIcons.DevCode, "Development", "Debug logs, buffer size, network timeout") { currentSection = SettingsSearchIndex.SEC_DEV } }
                    }

                    SettingsSearchIndex.SEC_LIST -> {
                        item { SectionHeader("Sorting & Layout") }
                        item {
                            ChoiceSettingRow("Sort videos by", s.sortOrder.label, SortOrder.entries.map { it.label }) { idx ->
                                viewModel.updateSettings { it.copy(sortOrder = SortOrder.entries[idx]) }
                            }
                        }
                        item { SwitchSettingRow("Ascending order", "A-Z / oldest-first when enabled", s.sortAscending) { v -> viewModel.updateSettings { it.copy(sortAscending = v) } } }
                        item {
                            SliderSettingRow("Grid view columns", "${s.gridColumns} columns", s.gridColumns.toFloat(), 2f..4f, 1) { v ->
                                viewModel.updateSettings { it.copy(gridColumns = v.roundToInt()) }
                            }
                        }

                        item { SectionHeader("Density & sizes") }
                        item {
                            ChoiceSettingRow("Folder row size", s.folderDensity.label, DensityPreset.entries.map { it.label }) { idx ->
                                viewModel.updateSettings { it.copy(folderDensity = DensityPreset.entries[idx]) }
                            }
                        }
                        if (s.folderDensity == DensityPreset.CUSTOM) {
                            item {
                                SliderSettingRow("Custom folder row height", "${s.folderCustomHeightDp} dp", s.folderCustomHeightDp.toFloat(), 44f..104f) { v ->
                                    viewModel.updateSettings { it.copy(folderCustomHeightDp = v.roundToInt()) }
                                }
                            }
                        }
                        item { SwitchSettingRow("Show folder size", "Display the total size of files in each folder", s.showFolderSize) { v -> viewModel.updateSettings { it.copy(showFolderSize = v) } } }
                        item {
                            ChoiceSettingRow("History card size", s.historyDensity.label, DensityPreset.entries.map { it.label }) { idx ->
                                viewModel.updateSettings { it.copy(historyDensity = DensityPreset.entries[idx]) }
                            }
                        }
                        if (s.historyDensity == DensityPreset.CUSTOM) {
                            item {
                                SliderSettingRow("Custom history card scale", "${s.historyCustomScalePct}%", s.historyCustomScalePct.toFloat(), 60f..150f) { v ->
                                    viewModel.updateSettings { it.copy(historyCustomScalePct = v.roundToInt()) }
                                }
                            }
                        }

                        item { SectionHeader("Display & Filtering") }
                        item { SwitchSettingRow("Show Local History strip", "Continue watching cards at top of Folders", s.showHistoryStrip) { v -> viewModel.updateSettings { it.copy(showHistoryStrip = v) } } }
                        item { SwitchSettingRow("Show thumbnails", "Black-frame-free video frames & album art", s.showThumbnails) { v -> viewModel.updateSettings { it.copy(showThumbnails = v) } } }
                        item { SwitchSettingRow("Show SRT subtitle badge", "Green SRT badge when companion subtitle exists", s.showSrtBadge) { v -> viewModel.updateSettings { it.copy(showSrtBadge = v) } } }
                        item { SwitchSettingRow("Hide file extensions in titles", "Hide .mp4 / .mkv suffix", s.hideFileExtensions) { v -> viewModel.updateSettings { it.copy(hideFileExtensions = v) } } }
                        item {
                            SliderSettingRow("New video badge window", if (s.newBadgeDays == 0) "Off" else "${s.newBadgeDays} days", s.newBadgeDays.toFloat(), 0f..30f) { v ->
                                viewModel.updateSettings { it.copy(newBadgeDays = v.roundToInt()) }
                            }
                        }
                        item { SwitchSettingRow("Show hidden folders", "Include folders starting with a dot", s.showHiddenFolders) { v -> viewModel.updateSettings { it.copy(showHiddenFolders = v) } } }
                        item {
                            SliderSettingRow("Hide videos shorter than", if (s.hideShortVideosSec == 0) "Off" else "${s.hideShortVideosSec} sec", s.hideShortVideosSec.toFloat(), 0f..120f) { v ->
                                viewModel.updateSettings { it.copy(hideShortVideosSec = v.roundToInt()) }
                            }
                        }
                        item { SwitchSettingRow("Enable Recycle Bin", "Keep deleted files recoverable before permanent removal", s.enableRecycleBin) { v -> viewModel.updateSettings { it.copy(enableRecycleBin = v) } } }
                        if (s.enableRecycleBin) {
                            item {
                                SliderSettingRow("Recycle Bin retention", "${s.recycleBinDays} days", s.recycleBinDays.toFloat(), 1f..90f) { v ->
                                    viewModel.updateSettings { it.copy(recycleBinDays = v.roundToInt()) }
                                }
                            }
                        }
                        item {
                            ActionSettingRow("Unhide all folders", "${s.hiddenFolderIds.size} hidden folder(s)") {
                                viewModel.unhideAllFolders()
                            }
                        }
                    }

                    SettingsSearchIndex.SEC_PLAYER -> {
                        item { SectionHeader("Playback & Screen") }
                        item {
                            ChoiceSettingRow("Screen orientation", s.orientation.label, OrientationMode.entries.map { it.label }) { idx ->
                                viewModel.updateSettings { it.copy(orientation = OrientationMode.entries[idx]) }
                            }
                        }
                        item {
                            ChoiceSettingRow("Default aspect ratio", s.defaultZoom.label, ZoomMode.entries.take(4).map { it.label }) { idx ->
                                viewModel.updateSettings { it.copy(defaultZoom = ZoomMode.entries[idx]) }
                            }
                        }
                        item { SwitchSettingRow("Keep screen on while playing", "Prevent screen timeout during playback", s.keepScreenOn) { v -> viewModel.updateSettings { it.copy(keepScreenOn = v) } } }
                        item {
                            SliderSettingRow("Hide controls after", "${s.controlsTimeoutSec} seconds", s.controlsTimeoutSec.toFloat(), 3f..5f) { v ->
                                viewModel.updateSettings { it.copy(controlsTimeoutSec = v.roundToInt()) }
                            }
                        }
                        item { SwitchSettingRow("Show remaining time", "Tap right timestamp in player to toggle", s.showRemainingTime) { v -> viewModel.updateSettings { it.copy(showRemainingTime = v) } } }
                        item { SwitchSettingRow("Resume playback", "Continue from last saved position", s.resumePlayback) { v -> viewModel.updateSettings { it.copy(resumePlayback = v) } } }
                        item { SwitchSettingRow("Play next video automatically", "Advance through folder or playlist queue", s.autoPlayNext) { v -> viewModel.updateSettings { it.copy(autoPlayNext = v) } } }

                        item { SectionHeader("Chrome & Seekbar") }
                        item {
                            ActionSettingRow("Customize player controls", "Move, resize, hide or change opacity") {
                                editingControls = true
                            }
                        }
                        item {
                            SliderSettingRow("Seekbar line thickness", String.format("%.1f dp", s.seekbarThicknessDp), s.seekbarThicknessDp, 1.5f..5.0f) { v ->
                                viewModel.updateSettings { it.copy(seekbarThicknessDp = v) }
                            }
                        }
                        item {
                            SliderSettingRow("Seekbar thumb diameter", "${s.seekbarThumbDp.roundToInt()} dp", s.seekbarThumbDp, 8f..20f) { v ->
                                viewModel.updateSettings { it.copy(seekbarThumbDp = v) }
                            }
                        }
                        item { SwitchSettingRow("Show Smart Enhance icon", "Sparkle enhancement button in top bar", s.showSmartEnhanceIcon) { v -> viewModel.updateSettings { it.copy(showSmartEnhanceIcon = v) } } }
                        item { SwitchSettingRow("Show decoder badge", "HW / HW+ / SW quick switcher in top bar", s.showDecoderBadge) { v -> viewModel.updateSettings { it.copy(showDecoderBadge = v) } } }
                        item { SwitchSettingRow("Long-press lock icon to unlock", "Prevents accidental taps while locked", s.lockLongPressToUnlock) { v -> viewModel.updateSettings { it.copy(lockLongPressToUnlock = v) } } }
                        item {
                            ActionSettingRow("Customise & reorder player shortcuts", "${s.visibleShortcuts.size} of ${PlayerAction.entries.size} enabled") {
                                currentSection = SettingsSearchIndex.SEC_SHORTCUTS
                            }
                        }

                        item { SectionHeader("Picture-in-Picture") }
                        item { SwitchSettingRow("Auto picture-in-picture", "YouTube-style auto PiP on Home press while playing", s.autoPipEnabled) { v -> viewModel.updateSettings { it.copy(autoPipEnabled = v) } } }
                        item { SwitchSettingRow("Back button enters PiP", "Enter PiP instead of closing when pressing Back", s.backEntersPip) { v -> viewModel.updateSettings { it.copy(backEntersPip = v) } } }
                        item { SwitchSettingRow("Show PiP transport controls", "Previous / Play-Pause / Next buttons inside PiP", s.showPipControls) { v -> viewModel.updateSettings { it.copy(showPipControls = v) } } }
                        item { SwitchSettingRow("Keep audio when PiP closes", "Continue audio in background after dismissing PiP", s.keepAudioWhenPipCloses) { v -> viewModel.updateSettings { it.copy(keepAudioWhenPipCloses = v) } } }
                        item { SwitchSettingRow("Play with screen off", "Keep video audio and music playing when locked", !s.pauseOnScreenOff) { v -> viewModel.updateSettings { it.copy(pauseOnScreenOff = !v) } } }
                    }

                    SettingsSearchIndex.SEC_GESTURES -> {
                        item { SectionHeader("Touch Gestures") }
                        item { SwitchSettingRow("Double tap to seek / play", "Left/right skip & center play/pause", s.enableDoubleTap) { v -> viewModel.updateSettings { it.copy(enableDoubleTap = v) } } }
                        item {
                            SliderSettingRow("Double-tap seek step", "${s.seekStepSec} seconds", s.seekStepSec.toFloat(), 5f..30f) { v ->
                                viewModel.updateSettings { it.copy(seekStepSec = v.roundToInt()) }
                            }
                        }
                        item { SwitchSettingRow("Brightness swipe (left half)", "Swipe up/down on left side", s.enableBrightnessGesture) { v -> viewModel.updateSettings { it.copy(enableBrightnessGesture = v) } } }
                        item { SwitchSettingRow("Volume swipe (right half)", "Swipe up/down on right side", s.enableVolumeGesture) { v -> viewModel.updateSettings { it.copy(enableVolumeGesture = v) } } }
                        item { SwitchSettingRow("Seek swipe (horizontal)", "Swipe left/right across video", s.enableSeekGesture) { v -> viewModel.updateSettings { it.copy(enableSeekGesture = v) } } }
                        item { SwitchSettingRow("Pinch to zoom", "Two-finger custom video zoom", s.enablePinchZoom) { v -> viewModel.updateSettings { it.copy(enablePinchZoom = v) } } }
                        item {
                            SliderSettingRow("Edge gesture guard zone", "${s.edgeGuardDp} dp", s.edgeGuardDp.toFloat(), 0f..48f) { v ->
                                viewModel.updateSettings { it.copy(edgeGuardDp = v.roundToInt()) }
                            }
                        }
                        item {
                            SliderSettingRow("Swipe sensitivity", String.format("%.1fx", s.gestureSensitivity), s.gestureSensitivity, 0.5f..2.0f) { v ->
                                viewModel.updateSettings { it.copy(gestureSensitivity = v) }
                            }
                        }
                        item { SwitchSettingRow("Haptic feedback", "Subtle vibration on long-press speed steps", s.hapticFeedback) { v -> viewModel.updateSettings { it.copy(hapticFeedback = v) } } }

                        item { SectionHeader("Seekbar Preview & Filmstrip") }
                        item { SwitchSettingRow("Seekbar thumbnail preview", "Show frame + time above finger while dragging", s.enableSeekPreview) { v -> viewModel.updateSettings { it.copy(enableSeekPreview = v) } } }
                        item {
                            ChoiceSettingRow("Preview card size", s.seekPreviewSize.label, SeekPreviewSize.entries.map { it.label }) { idx ->
                                viewModel.updateSettings { it.copy(seekPreviewSize = SeekPreviewSize.entries[idx]) }
                            }
                        }
                        item { SwitchSettingRow("Prefetch seek frames", "Warm up LRU cache in background while watching", s.seekPreviewPrefetch) { v -> viewModel.updateSettings { it.copy(seekPreviewPrefetch = v) } } }
                        item { SwitchSettingRow("Swipe-up filmstrip timeline", "Swipe up while dragging seekbar for YouTube-style strip", s.enableSwipeUpFilmstrip) { v -> viewModel.updateSettings { it.copy(enableSwipeUpFilmstrip = v) } } }

                        item { SectionHeader("Long-Press Speed (0.25x - 4.0x)") }
                        item { SwitchSettingRow("Long press for fast speed", "Hold video surface while playing", s.longPressSpeedEnabled) { v -> viewModel.updateSettings { it.copy(longPressSpeedEnabled = v) } } }
                        item {
                            ChoiceSettingRow(
                                title = "Remembered long-press speed",
                                current = MediaFormatters.formatSpeedStep(s.rememberedLongPressSpeed),
                                options = LongPressSpeedSteps.ALLOWED.map { MediaFormatters.formatSpeedStep(it) },
                            ) { idx ->
                                viewModel.updateSettings { it.copy(rememberedLongPressSpeed = LongPressSpeedSteps.ALLOWED[idx]) }
                            }
                        }
                        item {
                            ActionSettingRow("Reset long-press speed to 2.0x", "Current global value: ${MediaFormatters.formatSpeedStep(s.rememberedLongPressSpeed)}") {
                                viewModel.resetLongPressSpeed()
                            }
                        }
                        item {
                            SliderSettingRow("Long-press hold delay", "${s.longPressHoldDelayMs} ms", s.longPressHoldDelayMs.toFloat(), 200f..800f) { v ->
                                viewModel.updateSettings { it.copy(longPressHoldDelayMs = v.roundToInt().toLong()) }
                            }
                        }
                        item { SwitchSettingRow("Drag sideways to change speed", "Step through 0.25x..4.0x while holding", s.longPressDragEnabled) { v -> viewModel.updateSettings { it.copy(longPressDragEnabled = v) } } }
                        item { SwitchSettingRow("Return to previous speed on release", "Off keeps the selected speed after release", s.longPressRevertOnRelease) { v -> viewModel.updateSettings { it.copy(longPressRevertOnRelease = v) } } }
                    }

                    SettingsSearchIndex.SEC_DECODER -> {
                        item { SectionHeader("Video & Audio Decoding") }
                        item {
                            ChoiceSettingRow("Local files decoder", s.localDecoder.label, DecoderModeOption.entries.map { "${it.label} — ${it.description}" }) { idx ->
                                viewModel.updateSettings { it.copy(localDecoder = DecoderModeOption.entries[idx]) }
                            }
                        }
                        item {
                            ChoiceSettingRow("Network streams decoder", s.networkDecoder.label, DecoderModeOption.entries.map { "${it.label} — ${it.description}" }) { idx ->
                                viewModel.updateSettings { it.copy(networkDecoder = DecoderModeOption.entries[idx]) }
                            }
                        }
                        item { SwitchSettingRow("Use SW (FFmpeg) audio decoder first", "Guarantees AC3, E-AC3, DTS, TrueHD, FLAC, ALAC & Opus playback", s.swAudioDecoderFirst) { v -> viewModel.updateSettings { it.copy(swAudioDecoderFirst = v) } } }
                        item { SwitchSettingRow("Enable HW decoding for 4K", "Use Qualcomm/MediaCodec hardware decoder on 4K streams", s.enableHw4k) { v -> viewModel.updateSettings { it.copy(enableHw4k = v) } } }
                        item { SwitchSettingRow("Prefer zero-copy SurfaceView", "Best battery & 10-bit HDR smoothness; switches to TextureView automatically for mirror/flip/filters", s.preferSurfaceView) { v -> viewModel.updateSettings { it.copy(preferSurfaceView = v) } } }
                    }

                    SettingsSearchIndex.SEC_AUDIO -> {
                        item { SectionHeader("Audio Playback & DSP") }
                        item { SwitchSettingRow("Background play", "Continue audio when the app is minimized", s.backgroundPlayEnabled) { v -> viewModel.updateSettings { it.copy(backgroundPlayEnabled = v) } } }
                        item { SwitchSettingRow("Pause when headphones unplugged", "Automatically pause on Bluetooth or wired disconnect", s.pauseOnHeadphoneUnplug) { v -> viewModel.updateSettings { it.copy(pauseOnHeadphoneUnplug = v) } } }
                        item {
                            SliderSettingRow(
                                title = "Volume boost above 100%",
                                valueLabel = if (s.volumeBoostMb == 0) "Off" else "+${s.volumeBoostMb / 100} dB",
                                value = s.volumeBoostMb.toFloat(),
                                range = 0f..1500f,
                            ) { v ->
                                viewModel.updateSettings { it.copy(volumeBoostMb = (v / 100f).roundToInt() * 100) }
                            }
                        }
                        item { SwitchSettingRow("Keep voice pitch when speed changes", "Natural speech at 1.5x–4.0x speed", s.pitchCorrectionOnSpeed) { v -> viewModel.updateSettings { it.copy(pitchCorrectionOnSpeed = v) } } }
                        item {
                            ChoiceSettingRow("Stereo mode", s.stereoMode.label, StereoMode.entries.map { it.label }) { idx ->
                                viewModel.updateSettings { it.copy(stereoMode = StereoMode.entries[idx]) }
                            }
                        }
                        item { SwitchSettingRow("Automatic A/V sync", "Keep audio and video clocks synchronized", s.avSyncEnabled) { v -> viewModel.updateSettings { it.copy(avSyncEnabled = v) } } }
                    }

                    SettingsSearchIndex.SEC_SUBTITLE -> {
                        item { SectionHeader("Subtitle Layout & Text (Live)") }
                        item { SwitchSettingRow("Show subtitles automatically", "Enable embedded or matching subtitles by default", s.autoShowSubtitles) { v -> viewModel.updateSettings { it.copy(autoShowSubtitles = v) } } }
                        item {
                            ChoiceSettingRow(
                                "Alignment",
                                s.subtitleAlignment.label,
                                org.dpplayer.android.core.model.SubtitleAlignment.entries.map { it.label },
                            ) { idx ->
                                viewModel.updateSettings { it.copy(subtitleAlignment = org.dpplayer.android.core.model.SubtitleAlignment.entries[idx]) }
                            }
                        }
                        item {
                            ChoiceSettingRow(
                                "Font family",
                                s.subtitleFontFamily.label,
                                org.dpplayer.android.core.model.SubtitleFontFamily.entries.map { it.label },
                            ) { idx ->
                                viewModel.updateSettings { it.copy(subtitleFontFamily = org.dpplayer.android.core.model.SubtitleFontFamily.entries[idx]) }
                            }
                        }
                        item {
                            SliderSettingRow("Caption text size", "${s.subtitleTextSizeSp} sp", s.subtitleTextSizeSp.toFloat(), 10f..60f) { v ->
                                viewModel.updateSettings { it.copy(subtitleTextSizeSp = v.roundToInt()) }
                            }
                        }
                        item {
                            SliderSettingRow("Bottom margins", "${s.subtitleBottomMarginPct}", s.subtitleBottomMarginPct.toFloat(), 0f..40f) { v ->
                                viewModel.updateSettings { it.copy(subtitleBottomMarginPct = v.roundToInt()) }
                            }
                        }
                        item {
                            ColorSwatchSettingRow(
                                title = "Text colour",
                                selectedHex = s.subtitleTextColorHex,
                                swatches = listOf("#FFFFFF" to "White", "#FFEE58" to "Yellow", "#64B5F6" to "Blue", "#81C784" to "Green", "#FFAB91" to "Peach"),
                                onSelect = { hex -> viewModel.updateSettings { it.copy(subtitleTextColorHex = hex) } },
                            )
                        }
                        item { SwitchSettingRow("Bold text", "Render subtitle text in bold weight", s.subtitleBold) { v -> viewModel.updateSettings { it.copy(subtitleBold = v) } } }
                        item { SwitchSettingRow("Background box", "Dark translucent background behind subtitle lines", s.subtitleBackgroundBox) { v -> viewModel.updateSettings { it.copy(subtitleBackgroundBox = v) } } }
                        item { SwitchSettingRow("Subtitle panel", "Translucent caption panel backdrop", s.subtitlePanelEnabled) { v -> viewModel.updateSettings { it.copy(subtitlePanelEnabled = v) } } }
                        item { SwitchSettingRow("Fit subtitles into video size", "Keep captions constrained within video bounds", s.subtitleFitToVideo) { v -> viewModel.updateSettings { it.copy(subtitleFitToVideo = v) } } }
                        item { SectionHeader("Advanced Subtitle Rendering") }
                        item { SwitchSettingRow("Improve stroke rendering", "High-contrast crisp black outline", s.subtitleImproveStroke) { v -> viewModel.updateSettings { it.copy(subtitleImproveStroke = v, subtitleOutlineEnabled = v) } } }
                        item { SwitchSettingRow("Shadow", "Drop shadow behind subtitle characters", s.subtitleShadow) { v -> viewModel.updateSettings { it.copy(subtitleShadow = v) } } }
                        item { SwitchSettingRow("Fade out", "Smooth fade transition when subtitle cues end", s.subtitleFadeOut) { v -> viewModel.updateSettings { it.copy(subtitleFadeOut = v) } } }
                        item { SwitchSettingRow("Improve SSA rendering", "Apply embedded SSA/ASS styles", s.subtitleImproveSsa) { v -> viewModel.updateSettings { it.copy(subtitleImproveSsa = v) } } }
                        item { SwitchSettingRow("Improve complex scripts", "Better shaping for Indic, Arabic & RTL scripts", s.subtitleComplexScripts) { v -> viewModel.updateSettings { it.copy(subtitleComplexScripts = v) } } }
                        item { SwitchSettingRow("Ignore font specified in SSA subtitles", "Force chosen app font over embedded SSA font", s.subtitleIgnoreSsaFont) { v -> viewModel.updateSettings { it.copy(subtitleIgnoreSsaFont = v) } } }
                    }

                    SettingsSearchIndex.SEC_GENERAL -> {
                        item { SectionHeader("Appearance (Live)") }
                        item {
                            ChoiceSettingRow("Theme surface", s.themeMode.label, AppThemeMode.entries.map { it.label }) { idx ->
                                viewModel.updateSettings { it.copy(themeMode = AppThemeMode.entries[idx]) }
                            }
                        }
                        item {
                            ColorSwatchSettingRow(
                                title = "Accent colour",
                                selectedHex = s.accentColorHex,
                                swatches = listOf("#FF9850" to "Flame", "#64B5F6" to "Blue", "#38BDF8" to "Sky", "#34D399" to "Emerald", "#F59E0B" to "Amber", "#A78BFA" to "Violet", "#F43F5E" to "Rose"),
                                onSelect = { hex -> viewModel.updateSettings { it.copy(accentColorHex = hex) } },
                            )
                        }

                        item { SectionHeader("Network & Privacy") }
                        item {
                            val ytOptions = listOf(0 to "Best available", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p", -1 to "Audio only")
                            val curLabel = ytOptions.firstOrNull { it.first == s.youtubeDefaultQuality }?.second ?: "${s.youtubeDefaultQuality}p"
                            ChoiceSettingRow("YouTube default quality", curLabel, ytOptions.map { it.second }) { idx ->
                                viewModel.updateSettings { it.copy(youtubeDefaultQuality = ytOptions[idx].first) }
                            }
                        }
                        item { SwitchSettingRow("Biometric unlock for Private Folder", "Use fingerprint / face alongside PIN", s.privacyBiometricEnabled) { v -> viewModel.updateSettings { it.copy(privacyBiometricEnabled = v) } } }
                        item { SwitchSettingRow("Hide Private Folder from Recents", "Prevent screen preview capture when vault is open", s.privacyHideFromRecents) { v -> viewModel.updateSettings { it.copy(privacyHideFromRecents = v) } } }

                        item { SectionHeader("Data, Backup & System") }
                        item { ActionSettingRow("Notification settings", "Configure Android playback notifications") { navigator.onOpenSystemNotificationSettings() } }
                        item { ActionSettingRow("Clear watch history", "Removes history strip & saved resume positions") { viewModel.clearWatchHistory() } }
                        item { ActionSettingRow("Clear thumbnail cache", "Frees disk & memory thumbnail cache") { viewModel.clearThumbnailCache() } }
                        item {
                            val granted = navigator.hasAllFilesAccess()
                            ActionSettingRow(
                                title = "All files access (no delete popups)",
                                subtitle = if (granted) "Granted — instant delete, move & rename without popups" else "Tap to allow once so Android stops asking for every video",
                            ) { navigator.onOpenAllFilesAccessSettings() }
                        }
                        item {
                            val sizeLabel = if (state.errorLogSizeBytes > 0L) MediaFormatters.formatSize(state.errorLogSizeBytes) else "0 B (no errors recorded)"
                            ActionSettingRow("Export error & crash logs", "Save diagnostic crash/bug log file ($sizeLabel)") {
                                viewModel.requestExportErrorLogs(context)
                            }
                        }
                        item { ActionSettingRow("Back up settings", "Exports allowlisted preferences JSON (excludes PIN & vault)") { viewModel.requestBackupExport() } }
                        item { ActionSettingRow("Restore settings", "Imports a DP Player settings JSON backup") { navigator.onRequestImportSettingsJson(viewModel::importBackupJson) } }
                        item { ActionSettingRow("Reset all settings", "Restore every preference to DP Player defaults") { confirmResetAll = true } }
                        item {
                            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                                DpBrandMark(Modifier.size(44.dp))
                                Text("DP Player v3.0.0", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Ad-free, offline-first video & music player built with Kotlin, Jetpack Compose, Media3 & FFmpeg. English only.",
                                    color = palette.textSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }

                    SettingsSearchIndex.SEC_DEV -> {
                        item { SectionHeader("Diagnostics & Engine Tuning") }
                        item { SwitchSettingRow("Debug logs", "Log codec/decoder initialization under tag DPPlayer", s.debugLogsEnabled) { v -> viewModel.updateSettings { it.copy(debugLogsEnabled = v) } } }
                        item {
                            val sizeLabel = if (state.errorLogSizeBytes > 0L) MediaFormatters.formatSize(state.errorLogSizeBytes) else "No errors recorded yet"
                            ActionSettingRow("Export error & crash logs", "Exports only crashes, playback errors & bugs ($sizeLabel)") {
                                viewModel.requestExportErrorLogs(context)
                            }
                        }
                        item {
                            ActionSettingRow("Clear error & crash logs", "Delete stored diagnostic error log file") {
                                viewModel.clearErrorLogs()
                            }
                        }
                        item {
                            SliderSettingRow("Playback buffer size", "${s.bufferSizeSec} seconds", s.bufferSizeSec.toFloat(), 15f..180f) { v ->
                                viewModel.updateSettings { it.copy(bufferSizeSec = v.roundToInt()) }
                            }
                        }
                        item {
                            SliderSettingRow("Network stream timeout", "${s.networkTimeoutSec} seconds", s.networkTimeoutSec.toFloat(), 5f..60f) { v ->
                                viewModel.updateSettings { it.copy(networkTimeoutSec = v.roundToInt()) }
                            }
                        }
                    }

                    SettingsSearchIndex.SEC_SHORTCUTS -> {
                        item {
                            Text(
                                text = "Toggle visibility and reorder the 15 tools shown in the player chip row.",
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                            )
                        }
                        val orderedKeys = ShortcutOrderHelper.normalizedOrder(s.shortcutOrder)
                        items(orderedKeys, key = { it }) { key ->
                            val action = PlayerAction.fromKey(key) ?: return@items
                            val enabled = key in s.visibleShortcuts
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(MxIcons.forAction(action), contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(14.dp))
                                Text(action.label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                TextButton(onClick = { viewModel.moveShortcutUp(action) }) { Text("\u2191", color = Color.White, fontSize = 16.sp) }
                                TextButton(onClick = { viewModel.moveShortcutDown(action) }) { Text("\u2193", color = Color.White, fontSize = 16.sp) }
                                MxCheckbox(
                                    checked = enabled,
                                    onCheckedChange = { viewModel.toggleShortcut(action, it) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmResetAll) {
        AlertDialog(
            onDismissRequest = { confirmResetAll = false },
            containerColor = palette.dialogBg,
            title = { Text("Reset all settings?", color = Color.White) },
            text = { Text("All preferences will return to their default values. Your media files and playlists will not be affected.", color = palette.textSecondary) },
            dismissButton = { TextButton(onClick = { confirmResetAll = false }) { Text("CANCEL") } },
            confirmButton = {
                TextButton(onClick = { confirmResetAll = false; viewModel.resetAllSettings() }) {
                    Text("RESET", color = palette.badgeRed, fontWeight = FontWeight.Bold)
                }
            },
        )
    }
}

// ============================================================================
// REUSABLE MX SETTING ROW WIDGETS
// ============================================================================

@Composable
private fun SectionHeader(title: String) {
    val palette = LocalMxPalette.current
    Text(
        text = title.uppercase(),
        color = palette.accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun RootCategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val palette = LocalMxPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalMxPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            Text(subtitle, color = palette.textSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.width(12.dp))
        MxCheckbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun ActionSettingRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val palette = LocalMxPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(title, color = Color.White, fontSize = 15.sp)
        Text(subtitle, color = palette.textSecondary, fontSize = 12.sp)
    }
}

@Composable
private fun ChoiceSettingRow(
    title: String,
    current: String,
    options: List<String>,
    onSelectIndex: (Int) -> Unit,
) {
    val palette = LocalMxPalette.current
    var open by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = true }
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(title, color = Color.White, fontSize = 15.sp)
        Text(current, color = palette.accent, fontSize = 13.sp)
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = palette.dialogBg,
            title = { Text(title, color = Color.White, fontSize = 18.sp) },
            text = {
                Column {
                    options.forEachIndexed { idx, opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    open = false
                                    onSelectIndex(idx)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = opt == current || opt.startsWith(current),
                                onClick = {
                                    open = false
                                    onSelectIndex(idx)
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = palette.accent),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(opt, color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("CLOSE", color = palette.textSecondary) } },
        )
    }
}

@Composable
private fun SliderSettingRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
) {
    val palette = LocalMxPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = Color.White, fontSize = 15.sp)
            Text(valueLabel, color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        MxSleekSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
        )
    }
}

@Composable
private fun ColorSwatchSettingRow(
    title: String,
    selectedHex: String,
    swatches: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    val palette = LocalMxPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Text(title, color = Color.White, fontSize = 15.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            swatches.forEach { (hex, label) ->
                val active = selectedHex.equals(hex, ignoreCase = true)
                val color = MxPalette.parseHex(hex)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = if (active) 3.dp else 1.dp,
                                color = if (active) Color.White else Color(0x55FFFFFF),
                                shape = CircleShape,
                            )
                            .clickable { onSelect(hex) },
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(label, color = if (active) Color.White else palette.textSecondary, fontSize = 10.sp)
                }
            }
        }
    }
}
