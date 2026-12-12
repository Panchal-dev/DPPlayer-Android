package org.dpplayer.android.feature.player.panels

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxCircularKnob
import org.dpplayer.android.core.designsystem.MxIcons
import kotlin.math.roundToInt
import org.dpplayer.android.core.designsystem.MxSleekSlider
import org.dpplayer.android.core.designsystem.MxCheckbox
import org.dpplayer.android.core.designsystem.MxVerticalEqSlider
import org.dpplayer.android.core.model.AudioEffectCard
import org.dpplayer.android.core.model.AudioFxConfig
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.OnlineSubtitleHit
import org.dpplayer.android.core.network.subtitles.OnlineSubtitleClient
import kotlinx.coroutines.launch
import org.dpplayer.android.core.model.StereoMode
import org.dpplayer.android.core.model.VideoColorFilter
import org.dpplayer.android.feature.player.PlayerHostCallbacks
import org.dpplayer.android.feature.player.PlayerPanel
import org.dpplayer.android.feature.player.PlayerUiState
import org.dpplayer.android.feature.player.PlayerViewModel
import java.util.Locale

/** Shared right-aligned MX translucent gradient side panel container. */
@Composable
fun MxSidePanelScaffold(
    widthFractionLandscape: Float = 0.54f,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalMxPalette.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val widthFrac = if (isLandscape) widthFractionLandscape else 0.90f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x48000000))
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(widthFrac)
                .background(palette.sidePanelBrush)
                .clickable(enabled = true, onClick = {}) // swallow scrim clicks inside panel
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            content = content,
        )
    }
}

// ============================================================================
// 1. AUDIO EFFECT + EQUALIZER PANEL (mx_15, mx_16, mx_17)
// ============================================================================

@Composable
fun AudioEffectAndEqSidePanel(
    initialTab: Int,
    state: PlayerUiState,
    viewModel: PlayerViewModel,
) {
    val palette = LocalMxPalette.current
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    val fx = state.audioFx

    MxSidePanelScaffold(widthFractionLandscape = 0.56f, onDismiss = viewModel::closePanel) {
        // Tab header: Audio Effect | Equalizer with blue underline
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf("Audio Effect", "Equalizer").forEachIndexed { idx, label ->
                val selected = activeTab == idx
                Column(
                    modifier = Modifier.clickable { activeTab = idx },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.White else palette.textSecondary,
                        fontSize = 17.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(72.dp)
                            .height(3.dp)
                            .background(if (selected) palette.accent else Color.Transparent),
                    )
                }
            }
        }

        // Connected output device banner (Speaker / Wired / Bluetooth - DeviceName)
        Row(
            modifier = Modifier.padding(top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MxIcons.Headphones, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(text = fx.deviceLabel, color = palette.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }

        if (activeTab == 0) {
            // 3x2 grid of exact MX Audio Effect cards
            val cards = AudioEffectCard.entries
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cards.chunked(3).forEach { rowCards ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowCards.forEach { card ->
                            val selected = fx.card == card
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(90.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) palette.selectedCardFill else Color.Transparent)
                                    .border(
                                        width = if (selected) 2.dp else 1.5.dp,
                                        color = if (selected) palette.selectedCardBorder else palette.unselectedCardBorder,
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    .clickable { viewModel.selectAudioEffectCard(card) }
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = MxIcons.forAudioCard(card),
                                    contentDescription = card.label,
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = card.label,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Effects and Equalizer settings are saved independently for ${fx.deviceLabel}.",
                color = palette.textSecondary,
                fontSize = 12.sp,
            )
        } else {
            // Equalizer Page A: Switch + Plain-text preset strip + 5 vertical sliders
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(MxIcons.Equalizer, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Equalizer", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                MxCheckbox(
                    checked = fx.eqEnabled,
                    onCheckedChange = { on ->
                        viewModel.updateAudioFx { cur ->
                            cur.copy(eqEnabled = on, card = if (!on) AudioEffectCard.ORIGINAL else cur.card)
                        }
                    },
                )
            }

            val presetNames = listOf("Custom") + AudioFxConfig.EQ_PRESET_NAMES
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                presetNames.forEachIndexed { idx, name ->
                    val presetIdx = idx - 1
                    val selected = fx.presetIndex == presetIdx
                    Text(
                        text = name,
                        color = if (selected) palette.accent else Color.White,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.clickable {
                            viewModel.updateAudioFx { cur ->
                                val nextBands = if (presetIdx >= 0) AudioFxConfig.EQ_PRESET_BANDS[presetIdx] else cur.bandsDb
                                cur.copy(
                                    eqEnabled = true,
                                    presetIndex = presetIdx,
                                    card = AudioEffectCard.ORIGINAL,
                                    bandsDb = nextBands,
                                )
                            }
                        },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                for (i in 0 until 5) {
                    val db = fx.bandsDb.getOrElse(i) { 0 }
                    val hz = state.eqBandFreqsHz.getOrElse(i) { AudioFxConfig.DEFAULT_FREQS_HZ[i] }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$db dB",
                            color = if (fx.eqEnabled) Color.White else palette.textTertiary,
                            fontSize = 11.sp,
                        )
                        MxVerticalEqSlider(
                            valueDb = db,
                            minDb = -state.eqMaxDb,
                            maxDb = state.eqMaxDb,
                            enabled = fx.eqEnabled,
                            onValueChange = { newVal ->
                                viewModel.updateAudioFx { cur ->
                                    val updated = cur.bandsDb.toMutableList()
                                    while (updated.size < 5) updated.add(0)
                                    updated[i] = newVal
                                    cur.copy(
                                        eqEnabled = true,
                                        presetIndex = -1,
                                        card = AudioEffectCard.ORIGINAL,
                                        bandsDb = updated,
                                    )
                                }
                            },
                        )
                        Text(text = "$hz Hz", color = palette.textSecondary, fontSize = 11.sp)
                    }
                }
            }

            HorizontalDivider(color = palette.divider, modifier = Modifier.padding(vertical = 10.dp))

            // Equalizer Page B: Reverb dropdown + Bass Boost & Virtualizer rotary knobs
            var reverbMenuOpen by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(MxIcons.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Reverb", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box {
                    Text(
                        text = "${AudioFxConfig.REVERB_NAMES.getOrElse(fx.reverbIndex) { "None" }}  \u25BE",
                        color = palette.accent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable { reverbMenuOpen = true },
                    )
                    DropdownMenu(
                        expanded = reverbMenuOpen,
                        onDismissRequest = { reverbMenuOpen = false },
                        containerColor = palette.dialogBg,
                    ) {
                        AudioFxConfig.REVERB_NAMES.forEachIndexed { idx, name ->
                            DropdownMenuItem(
                                text = { Text(name, color = if (idx == fx.reverbIndex) palette.accent else Color.White) },
                                onClick = {
                                    reverbMenuOpen = false
                                    viewModel.updateAudioFx { it.copy(reverbIndex = idx) }
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MxCircularKnob(
                        valuePct = fx.bassBoostPct,
                        onValueChange = { pct ->
                            viewModel.updateAudioFx { it.copy(bassBoostPct = pct, card = AudioEffectCard.ORIGINAL) }
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Bass Boost", color = Color.White, fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MxCircularKnob(
                        valuePct = fx.virtualizerPct,
                        onValueChange = { pct ->
                            viewModel.updateAudioFx { it.copy(virtualizerPct = pct, card = AudioEffectCard.ORIGINAL) }
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Virtualizer", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}

// ============================================================================
// 2. AUDIO TRACK PANEL (mx_27)
// ============================================================================

@Composable
fun AudioTrackSidePanel(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
) {
    val palette = LocalMxPalette.current
    var stereoMenuOpen by remember { mutableStateOf(false) }

    MxSidePanelScaffold(widthFractionLandscape = 0.50f, onDismiss = viewModel::closePanel) {
        Text("Audio Track", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        if (state.engine.audioTracks.isEmpty()) {
            Text("No embedded audio tracks", color = palette.textSecondary, fontSize = 14.sp)
        } else {
            state.engine.audioTracks.forEachIndexed { idx, track ->
                val selected = !state.engine.audioDisabled && track.isSelected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectAudioTrack(track) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { viewModel.selectAudioTrack(track) },
                        colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.textSecondary),
                    )
                    Text(
                        text = "Audio track #${idx + 1} - ${track.displayName}",
                        color = Color.White,
                        fontSize = 14.sp,
                    )
                }
            }
        }

        // Disable radio
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.selectAudioTrack(null) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = state.engine.audioDisabled,
                onClick = { viewModel.selectAudioTrack(null) },
                colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.textSecondary),
            )
            Text("Disable", color = Color.White, fontSize = 14.sp)
        }

        // Use SW audio decoder checkbox
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.toggleSwAudioDecoder(!state.settings.swAudioDecoderFirst) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MxCheckbox(
                checked = state.settings.swAudioDecoderFirst,
                onCheckedChange = viewModel::toggleSwAudioDecoder,
            )
            Text("Use SW audio decoder", color = Color.White, fontSize = 14.sp)
        }

        HorizontalDivider(color = palette.divider, modifier = Modifier.padding(vertical = 8.dp))

        // Open external audio file
        SidePanelActionRow(label = "Open external audio") {
            viewModel.closePanel()
            host.onPickExternalAudio()
        }

        // Stereo mode picker
        Box {
            SidePanelActionRow(label = "Stereo mode", value = state.settings.stereoMode.label) {
                stereoMenuOpen = true
            }
            DropdownMenu(
                expanded = stereoMenuOpen,
                onDismissRequest = { stereoMenuOpen = false },
                containerColor = palette.dialogBg,
            ) {
                StereoMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(mode.label, color = if (state.settings.stereoMode == mode) palette.accent else Color.White) },
                        onClick = {
                            stereoMenuOpen = false
                            viewModel.selectStereoMode(mode)
                        },
                    )
                }
            }
        }

        // Synchronization stepper (- / 0.00s / +)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Synchronization", color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
            OutlineCircleButton(text = "\u2212") { viewModel.bumpAudioSync(-50L) }
            Text(
                text = String.format(Locale.US, "%.2fs", state.engine.audioOffsetMs / 1000f),
                color = Color.White,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(64.dp),
            )
            OutlineCircleButton(text = "+") { viewModel.bumpAudioSync(50L) }
        }

        // AV sync checkbox
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.toggleAvSync(!state.settings.avSyncEnabled) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MxCheckbox(
                checked = state.settings.avSyncEnabled,
                onCheckedChange = viewModel::toggleAvSync,
            )
            Text("AV sync", color = Color.White, fontSize = 14.sp)
        }
    }
}

// ============================================================================
// 3. EXACT MX SUBTITLE & SUBTITLES CUSTOMIZATION SIDE PANEL (image_c772ae/ad/ab)
// ============================================================================

@Composable
fun SubtitlesSidePanel(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
) {
    var subPage by remember { mutableIntStateOf(0) } // 0 = Main, 1 = Customization, 2 = Online Search

    when (subPage) {
        1 -> SubtitlesCustomizationView(
            state = state,
            viewModel = viewModel,
            onBackToMain = { subPage = 0 },
            onDismiss = viewModel::closePanel,
        )
        2 -> OnlineSubtitlesSearchView(
            state = state,
            viewModel = viewModel,
            onBackToMain = { subPage = 0 },
            onDismiss = viewModel::closePanel,
        )
        else -> SubtitlesMainView(
            state = state,
            viewModel = viewModel,
            host = host,
            onOpenCustomization = { subPage = 1 },
            onOpenOnlineSearch = { subPage = 2 },
            onDismiss = viewModel::closePanel,
        )
    }
}

@Composable
private fun SubtitlesMainView(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
    onOpenCustomization: () -> Unit,
    onOpenOnlineSearch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    val s = state.settings
    var settingsExpanded by remember { mutableStateOf(true) }

    MxSidePanelScaffold(widthFractionLandscape = 0.52f, onDismiss = onDismiss) {
        Text("Subtitle", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))

        // Row 1: Folder icon + "Open"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    viewModel.closePanel()
                    host.onPickExternalSubtitle()
                }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MxIcons.FolderOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text("Open", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Normal)
        }

        // Row 2: Online Subtitles Search & 1-Tap Download
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenOnlineSearch)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MxIcons.Download, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text("Online Subtitles", color = Color.White, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
            Icon(MxIcons.ChevronRight, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
        }

        Spacer(Modifier.height(8.dp))

        // Outlined rounded-rectangle track cards with MxCheckbox (exact MX look)
        if (state.engine.subtitleTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "No embedded subtitle tracks. Tap Open to load .srt / .vtt / .ass",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.engine.subtitleTracks.forEach { track ->
                    val checked = !state.engine.subtitlesDisabled && track.isSelected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x22000000))
                            .border(
                                width = 1.dp,
                                color = if (checked) Color(0x99FFFFFF) else Color(0x44FFFFFF),
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable {
                                if (checked) viewModel.selectSubtitleTrack(null) else viewModel.selectSubtitleTrack(track)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MxCheckbox(
                            checked = checked,
                            onCheckedChange = { on -> viewModel.selectSubtitleTrack(if (on) track else null) },
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = track.displayName,
                            color = Color.White,
                            fontSize = 14.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Expandable "Settings" header row (Gear icon + Settings + ▲/▼ caret)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { settingsExpanded = !settingsExpanded }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MxIcons.Settings, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text("Settings", color = Color.White, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
            Text(
                text = if (settingsExpanded) "\u25B4" else "\u25BE",
                color = Color.White,
                fontSize = 14.sp,
            )
        }

        if (settingsExpanded) {
            Spacer(Modifier.height(6.dp))

            // Synchronization: (-) [ 0.0s ] (+)
            MxValueStepperRow(
                label = "Synchronization",
                valueText = String.format(Locale.US, "%.1fs", s.subtitleSyncOffsetMs / 1000f),
                onDecrement = { viewModel.bumpSubtitleSyncMs(-100L) },
                onReset = viewModel::resetSubtitleSync,
                onIncrement = { viewModel.bumpSubtitleSyncMs(100L) },
            )

            Spacer(Modifier.height(10.dp))

            // Speed: (-) [ 100.0% ] (+)
            MxValueStepperRow(
                label = "Speed",
                valueText = String.format(Locale.US, "%.1f%%", s.subtitleSpeedPercent),
                onDecrement = { viewModel.bumpSubtitleSpeedPct(-0.5f) },
                onReset = viewModel::resetSubtitleSpeed,
                onIncrement = { viewModel.bumpSubtitleSpeedPct(0.5f) },
            )

            Spacer(Modifier.height(10.dp))

            // [ ] Panel
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.updateSubtitleSettings { it.copy(subtitlePanelEnabled = !it.subtitlePanelEnabled) } }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MxCheckbox(
                    checked = s.subtitlePanelEnabled,
                    onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitlePanelEnabled = on) } },
                )
                Spacer(Modifier.width(6.dp))
                Text("Panel", color = Color.White, fontSize = 15.sp)
            }

            Spacer(Modifier.height(4.dp))

            // Customization -> opens Subtitles Customization sub-view in-place!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenCustomization)
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Customization", color = Color.White, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                Icon(MxIcons.ChevronRight, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun SubtitlesCustomizationView(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onBackToMain: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    val s = state.settings
    var alignMenuOpen by remember { mutableStateOf(false) }
    var fontMenuOpen by remember { mutableStateOf(false) }
    var showBgColorPicker by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(true) }

    MxSidePanelScaffold(widthFractionLandscape = 0.56f, onDismiss = onDismiss) {
        // Header: <- Subtitles Customization
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBackToMain, modifier = Modifier.size(34.dp)) {
                Icon(MxIcons.Back, contentDescription = "Back to Subtitle", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text("Subtitles Customization", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(14.dp))

        // ==================== LAYOUT SECTION (image_c772ad.jpg) ====================
        Text("Layout", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))

        // Alignment dropdown (Left / Center / Right)
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { alignMenuOpen = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Alignment", color = Color.White, fontSize = 14.5.sp, modifier = Modifier.width(114.dp))
                Text(s.subtitleAlignment.label, color = Color.White, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                Text("\u25BE", color = Color.White, fontSize = 14.sp)
            }
            DropdownMenu(
                expanded = alignMenuOpen,
                onDismissRequest = { alignMenuOpen = false },
                containerColor = palette.dialogBg,
            ) {
                org.dpplayer.android.core.model.SubtitleAlignment.entries.forEach { al ->
                    DropdownMenuItem(
                        text = { Text(al.label, color = if (s.subtitleAlignment == al) palette.accent else Color.White) },
                        onClick = {
                            alignMenuOpen = false
                            viewModel.updateSubtitleSettings { it.copy(subtitleAlignment = al) }
                        },
                    )
                }
            }
        }

        // Bottom margins slider (0..40) + right numeric readout
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Bottom margins", color = Color.White, fontSize = 14.5.sp, modifier = Modifier.width(114.dp))
            MxSleekSlider(
                value = s.subtitleBottomMarginPct.toFloat(),
                onValueChange = { v -> viewModel.updateSubtitleSettings { it.copy(subtitleBottomMarginPct = v.roundToInt()) } },
                valueRange = 0f..40f,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${s.subtitleBottomMarginPct}",
                color = Color.White,
                fontSize = 14.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(30.dp),
            )
        }

        // [ ] Background + checkered swatch box
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MxCheckbox(
                checked = s.subtitleBackgroundBox,
                onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleBackgroundBox = on) } },
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Background",
                color = Color.White,
                fontSize = 14.5.sp,
                modifier = Modifier.clickable {
                    viewModel.updateSubtitleSettings { it.copy(subtitleBackgroundBox = !it.subtitleBackgroundBox) }
                },
            )
            Spacer(Modifier.width(14.dp))
            val bgSwatchColor = org.dpplayer.android.core.designsystem.MxPalette.parseHex(s.subtitleBackgroundColorHex, Color(0x99000000))
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 24.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF5A5E66))
                    .background(if (s.subtitleBackgroundBox) bgSwatchColor else Color(0x5522242A))
                    .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(4.dp))
                    .clickable { showBgColorPicker = !showBgColorPicker },
            )
        }

        if (showBgColorPicker) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 42.dp, top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf("#66000000", "#99000000", "#CC000000", "#CC102038", "#AA2C2C2E").forEach { hex ->
                    val col = org.dpplayer.android.core.designsystem.MxPalette.parseHex(hex, Color.Black)
                    val active = s.subtitleBackgroundColorHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(col)
                            .border(if (active) 2.dp else 1.dp, if (active) palette.accent else Color(0x88FFFFFF), CircleShape)
                            .clickable {
                                viewModel.updateSubtitleSettings { it.copy(subtitleBackgroundBox = true, subtitleBackgroundColorHex = hex) }
                                showBgColorPicker = false
                            },
                    )
                }
            }
        }

        // [v] Fit subtitles into video size
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.updateSubtitleSettings { it.copy(subtitleFitToVideo = !it.subtitleFitToVideo) } }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MxCheckbox(
                checked = s.subtitleFitToVideo,
                onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleFitToVideo = on) } },
            )
            Spacer(Modifier.width(6.dp))
            Text("Fit subtitles into video size", color = Color.White, fontSize = 14.5.sp)
        }

        Spacer(Modifier.height(14.dp))

        // ==================== TEXT SECTION (image_c772ad.jpg) ====================
        Text("Text", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))

        // Font dropdown
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { fontMenuOpen = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Font", color = Color.White, fontSize = 14.5.sp, modifier = Modifier.width(72.dp))
                Text(s.subtitleFontFamily.label, color = Color.White, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                Text("\u25BE", color = Color.White, fontSize = 14.sp)
            }
            DropdownMenu(
                expanded = fontMenuOpen,
                onDismissRequest = { fontMenuOpen = false },
                containerColor = palette.dialogBg,
            ) {
                org.dpplayer.android.core.model.SubtitleFontFamily.entries.forEach { font ->
                    DropdownMenuItem(
                        text = { Text(font.label, color = if (s.subtitleFontFamily == font) palette.accent else Color.White) },
                        onClick = {
                            fontMenuOpen = false
                            viewModel.updateSubtitleSettings { it.copy(subtitleFontFamily = font) }
                        },
                    )
                }
            }
        }

        // Size slider (10..60, default 22) + live numeric value on right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Size", color = Color.White, fontSize = 14.5.sp, modifier = Modifier.width(72.dp))
            MxSleekSlider(
                value = s.subtitleTextSizeSp.toFloat(),
                onValueChange = { v -> viewModel.setSubtitleTextSizeSp(v.roundToInt()) },
                valueRange = 10f..60f,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${s.subtitleTextSizeSp}",
                color = Color.White,
                fontSize = 14.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(32.dp),
            )
        }

        // Text Color swatches + Bold toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Color", color = Color.White, fontSize = 14.5.sp, modifier = Modifier.width(72.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                listOf("#FFFFFF", "#FFEE58", "#64B5F6", "#81C784", "#FFAB91").forEach { hex ->
                    val col = org.dpplayer.android.core.designsystem.MxPalette.parseHex(hex, Color.White)
                    val active = s.subtitleTextColorHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(col)
                            .border(if (active) 2.5.dp else 1.dp, if (active) palette.accent else Color(0x66FFFFFF), CircleShape)
                            .clickable { viewModel.updateSubtitleSettings { it.copy(subtitleTextColorHex = hex) } },
                    )
                }
            }
            MxCheckbox(
                checked = s.subtitleBold,
                onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleBold = on) } },
            )
            Text("Bold", color = Color.White, fontSize = 13.5.sp)
        }

        Spacer(Modifier.height(14.dp))

        // ==================== ADVANCED SECTION (image_c772ab.jpg) ====================
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { advancedExpanded = !advancedExpanded }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Advanced", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                text = if (advancedExpanded) "\u25B4" else "\u25BE",
                color = palette.accent,
                fontSize = 14.sp,
            )
        }

        if (advancedExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x55101218))
                    .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MxSubCheckRow(
                    label = "Improve stroke rendering",
                    checked = s.subtitleImproveStroke,
                    onCheckedChange = { on ->
                        viewModel.updateSubtitleSettings { it.copy(subtitleImproveStroke = on, subtitleOutlineEnabled = on) }
                    },
                )

                // Exact 2-column row: Shadow | Fade out
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.updateSubtitleSettings { it.copy(subtitleShadow = !it.subtitleShadow) } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MxCheckbox(
                            checked = s.subtitleShadow,
                            onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleShadow = on) } },
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Shadow", color = Color.White, fontSize = 14.sp)
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.updateSubtitleSettings { it.copy(subtitleFadeOut = !it.subtitleFadeOut) } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MxCheckbox(
                            checked = s.subtitleFadeOut,
                            onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleFadeOut = on) } },
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Fade out", color = Color.White, fontSize = 14.sp)
                    }
                }

                MxSubCheckRow(
                    label = "Improve SSA rendering",
                    checked = s.subtitleImproveSsa,
                    onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleImproveSsa = on) } },
                )
                MxSubCheckRow(
                    label = "Improve the rendering of complex scripts",
                    checked = s.subtitleComplexScripts,
                    onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleComplexScripts = on) } },
                )
                MxSubCheckRow(
                    label = "Ignore font specified in SSA subtitles",
                    checked = s.subtitleIgnoreSsaFont,
                    onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleIgnoreSsaFont = on) } },
                )
                MxSubCheckRow(
                    label = "Ignore broken fonts specified in SSA subtitles (experimental)",
                    checked = s.subtitleIgnoreBrokenSsaFont,
                    onCheckedChange = { on -> viewModel.updateSubtitleSettings { it.copy(subtitleIgnoreBrokenSsaFont = on) } },
                )
            }
        }
    }
}

@Composable
private fun MxSubCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MxCheckbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(6.dp))
        Text(text = label, color = Color.White, fontSize = 14.sp, lineHeight = 18.sp)
    }
}

/** Exact MX translucent (-) [ value ] (+) stepper row used for Subtitle Sync & Speed. */
@Composable
private fun MxValueStepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onReset: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = Color.White, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0x33FFFFFF))
                .clickable(onClick = onDecrement),
            contentAlignment = Alignment.Center,
        ) {
            Text("\u2212", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .width(86.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x2BFFFFFF))
                .clickable(onClick = onReset),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = valueText, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0x33FFFFFF))
                .clickable(onClick = onIncrement),
            contentAlignment = Alignment.Center,
        ) {
            Text("+", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ============================================================================
// 4. MORE PANEL (mx_25, mx_28) — 4x3 Grid + Red dots on Favourite & Add To Playlist
// ============================================================================

@Composable
fun MoreSidePanel(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
) {
    val palette = LocalMxPalette.current

    data class MoreTile(
        val icon: ImageVector,
        val label: String,
        val showRedDot: Boolean = false,
        val iconTint: Color = Color.White,
        val onClick: () -> Unit,
    )

    val tiles = listOf(
        MoreTile(MxIcons.Queue, "Playing Queue") { viewModel.openPanel(PlayerPanel.Queue) },
        MoreTile(MxIcons.AspectRatio, "Aspect Ratio") { viewModel.openPanel(PlayerPanel.Zoom) },
        MoreTile(MxIcons.Equalizer, "Display Settings") { viewModel.openPanel(PlayerPanel.DisplaySettings) },
        MoreTile(MxIcons.Bookmark, "Bookmark") { viewModel.openPanel(PlayerPanel.Bookmarks) },
        MoreTile(MxIcons.Chapters, "Chapters", showRedDot = state.engine.chapters.isNotEmpty()) {
            viewModel.openPanel(PlayerPanel.Chapters)
        },
        MoreTile(MxIcons.Cut, "Cut") { viewModel.openPanel(PlayerPanel.CutTrim) },
        MoreTile(
            icon = if (state.isFavourite) MxIcons.FavoriteFilled else MxIcons.FavoriteBorder,
            label = "Favourite",
            showRedDot = !state.isFavourite,
            iconTint = if (state.isFavourite) palette.badgeRed else Color.White,
        ) {
            viewModel.toggleFavourite()
            viewModel.closePanel()
        },
        MoreTile(MxIcons.PlaylistAdd, "Add To Playlist", showRedDot = true) {
            viewModel.openPanel(PlayerPanel.AddToPlaylist)
        },
        MoreTile(MxIcons.Info, "Information") { viewModel.openPanel(PlayerPanel.Information) },
        MoreTile(MxIcons.Share, "Share") {
            val uri = state.engine.currentUri
            viewModel.closePanel()
            if (uri != null) host.onShareCurrentItem(uri)
        },
        MoreTile(MxIcons.Network, "Network Stream") { viewModel.openPanel(PlayerPanel.NetworkStream) },
        MoreTile(MxIcons.Tutorial, "Tutorial") { viewModel.openPanel(PlayerPanel.Tutorial) },
        MoreTile(MxIcons.MoreHoriz, "More") {
            viewModel.closePanel()
            host.onOpenSettings(null)
        },
    )

    MxSidePanelScaffold(widthFractionLandscape = 0.54f, onDismiss = viewModel::closePanel) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            tiles.chunked(4).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    row.forEach { t ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = t.onClick)
                                .padding(horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, Color(0x99FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(t.icon, contentDescription = t.label, tint = t.iconTint, modifier = Modifier.size(24.dp))
                                if (t.showRedDot) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(palette.badgeRed),
                                    )
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = t.label,
                                color = Color.White,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                lineHeight = 13.sp,
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = palette.divider, modifier = Modifier.padding(vertical = 12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Video Display", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            MxCheckbox(
                checked = state.videoDisplayEnabled,
                onCheckedChange = viewModel::setVideoDisplayEnabled,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Shortcuts", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            MxCheckbox(
                checked = state.settings.showQuickChips,
                onCheckedChange = viewModel::toggleQuickChipsVisible,
            )
        }
        SidePanelActionRow(label = "Customise Items") {
            viewModel.openPanel(PlayerPanel.CustomiseItems)
        }
    }
}

// ============================================================================
// 5. PLAYING QUEUE, DISPLAY SETTINGS & BOOKMARKS SIDE PANELS
// ============================================================================

@Composable
fun QueueSidePanel(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
) {
    val palette = LocalMxPalette.current
    MxSidePanelScaffold(widthFractionLandscape = 0.54f, onDismiss = viewModel::closePanel) {
        Text("Playing Queue", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        state.engine.queueTitles.forEachIndexed { idx, title ->
            val current = idx == state.engine.currentQueueIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        viewModel.bridge.skipToQueueIndex(idx)
                        viewModel.closePanel()
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${idx + 1}.",
                    color = if (current) palette.accent else palette.textSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.width(28.dp),
                )
                Text(
                    text = title,
                    color = if (current) palette.accent else Color.White,
                    fontSize = 14.sp,
                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun DisplaySettingsSidePanel(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
) {
    val palette = LocalMxPalette.current
    var brightness by remember { mutableFloatStateOf(host.onGetBrightness()) }
    val cf = state.colorFilter

    MxSidePanelScaffold(widthFractionLandscape = 0.50f, onDismiss = viewModel::closePanel) {
        Text("Display Settings", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))

        DisplaySliderRow("Brightness", brightness, 0.01f..1f) {
            brightness = it
            host.onSetBrightness(it)
        }
        DisplaySliderRow("Contrast", cf.contrast, 0.5f..1.5f) { v ->
            viewModel.updateColorFilter { it.copy(contrast = v) }
        }
        DisplaySliderRow("Saturation", cf.saturation, 0f..2f) { v ->
            viewModel.updateColorFilter { it.copy(saturation = v) }
        }
        DisplaySliderRow("Hue", cf.hue, -180f..180f) { v ->
            viewModel.updateColorFilter { it.copy(hue = v) }
        }
        DisplaySliderRow("Gamma", cf.gamma, 0.7f..1.4f) { v ->
            viewModel.updateColorFilter { it.copy(gamma = v) }
        }

        Spacer(Modifier.height(8.dp))
        SidePanelActionRow(label = "Reset Display Filters", value = "Reset") {
            viewModel.updateColorFilter { VideoColorFilter(smartEnhance = it.smartEnhance) }
        }
    }
}

@Composable
private fun DisplaySliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    val palette = LocalMxPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, color = palette.textSecondary, fontSize = 13.sp)
        MxSleekSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
        )
    }
}

@Composable
fun BookmarksSidePanel(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
) {
    val palette = LocalMxPalette.current
    MxSidePanelScaffold(widthFractionLandscape = 0.50f, onDismiss = viewModel::closePanel) {
        Text("Bookmarks", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))

        SidePanelActionRow(
            label = "Add bookmark at ${MediaFormatters.formatTime(viewModel.bridge.progressState.value.positionMs)}",
            value = "+ Add",
        ) {
            viewModel.addBookmarkAtCurrentPosition()
        }

        HorizontalDivider(color = palette.divider, modifier = Modifier.padding(vertical = 8.dp))

        if (state.bookmarks.isEmpty()) {
            Text("No bookmarks saved for this video yet.", color = palette.textSecondary, fontSize = 13.sp)
        } else {
            state.bookmarks.forEach { bm ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.bridge.seekTo(bm.positionMs)
                            viewModel.closePanel()
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(MxIcons.Bookmark, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = MediaFormatters.formatTime(bm.positionMs),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.removeBookmark(bm.id) }, modifier = Modifier.size(32.dp)) {
                        Icon(MxIcons.Close, contentDescription = "Delete bookmark", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            SidePanelActionRow(label = "Clear all bookmarks", value = "Clear") {
                viewModel.clearBookmarks()
            }
        }
    }
}

@Composable
private fun SidePanelActionRow(
    label: String,
    value: String? = null,
    onClick: () -> Unit,
) {
    val palette = LocalMxPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(text = value, color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun OutlineCircleButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .border(1.5.dp, Color(0x99FFFFFF), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}
// ============================================================================
// ONLINE SUBTITLES SEARCH & 1-TAP DOWNLOAD (INSIDE SUBTITLE SIDE PANEL)
// ============================================================================

@Composable
private fun OnlineSubtitlesSearchView(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onBackToMain: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    val scope = rememberCoroutineScope()
    var query by remember(state.engine.currentTitle) {
        mutableStateOf(OnlineSubtitleClient.cleanQueryTitle(state.engine.currentTitle))
    }
    var langCode by remember { mutableStateOf("eng") }
    var searching by remember { mutableStateOf(false) }
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var hits by remember { mutableStateOf<List<OnlineSubtitleHit>>(emptyList()) }

    fun triggerSearch() {
        if (query.isBlank()) return
        searching = true
        errorMsg = null
        scope.launch {
            viewModel.searchOnlineSubtitles(query, langCode)
                .onSuccess {
                    hits = it
                    if (it.isEmpty()) errorMsg = "No subtitles found. Try a shorter movie or episode name."
                }
                .onFailure { err ->
                    errorMsg = err.message ?: "Could not reach OpenSubtitles. Check internet connection."
                }
            searching = false
        }
    }

    LaunchedEffect(Unit) {
        if (query.isNotBlank()) triggerSearch()
    }

    MxSidePanelScaffold(widthFractionLandscape = 0.56f, onDismiss = onDismiss) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onBackToMain)
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MxIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text("Online Subtitles", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            label = { Text("Movie or Episode Name") },
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("eng" to "English", "hin" to "Hindi", "all" to "All").forEach { (code, lbl) ->
                val sel = langCode == code
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (sel) palette.selectedCardFill else Color(0x33FFFFFF))
                        .clickable { langCode = code }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(lbl, color = if (sel) palette.accent else Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.actionColor)
                    .clickable(enabled = !searching) { triggerSearch() }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text("Search", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(12.dp))

        when {
            searching -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Searching subtitles...", color = palette.textSecondary, fontSize = 14.sp)
                }
            }
            errorMsg != null -> {
                Text(errorMsg.orEmpty(), color = palette.textSecondary, fontSize = 13.sp)
            }
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    hits.forEach { hit ->
                        val busy = downloadingId == hit.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x28000000))
                                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(8.dp))
                                .clickable(enabled = downloadingId == null) {
                                    downloadingId = hit.id
                                    scope.launch {
                                        viewModel.downloadAndAttachSubtitle(hit)
                                            .onSuccess { viewModel.closePanel() }
                                            .onFailure { err ->
                                                errorMsg = err.message ?: "Download failed"
                                            }
                                        downloadingId = null
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = hit.fileName,
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${hit.languageName}  \u00B7  ${hit.format.uppercase(Locale.US)}  \u00B7  ${hit.downloadCount} downloads",
                                    color = palette.textSecondary,
                                    fontSize = 11.5.sp,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (busy) {
                                CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(MxIcons.Download, contentDescription = "Download", tint = palette.accent, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// EMBEDDED CHAPTERS & SKIP INTRO SIDE PANEL (MKV / MP4 / ID3)
// ============================================================================

@Composable
fun ChaptersSidePanel(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
) {
    val palette = LocalMxPalette.current
    val chapters = state.engine.chapters
    val pos = viewModel.bridge.progressState.value.positionMs
    val activeIdx = chapters.indexOfLast { it.startMs <= pos + 500L }

    MxSidePanelScaffold(widthFractionLandscape = 0.50f, onDismiss = viewModel::closePanel) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Chapters", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.actionColor.copy(alpha = 0.25f))
                    .clickable {
                        viewModel.skipIntroOrNextChapter()
                        viewModel.closePanel()
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (chapters.isNotEmpty()) "Next Chapter" else "Skip +85s",
                    color = palette.accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (chapters.isEmpty()) {
            Text(
                text = "No embedded MKV / MP4 chapters found in this file. You can still use Skip +85s above or Bookmarks for quick jumps.",
                color = palette.textSecondary,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chapters.forEachIndexed { idx, ch ->
                    val current = idx == activeIdx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (current) palette.selectedCardFill else Color(0x22000000))
                            .border(
                                1.dp,
                                if (current) palette.selectedCardBorder else Color(0x33FFFFFF),
                                RoundedCornerShape(8.dp),
                            )
                            .clickable {
                                viewModel.jumpToChapter(ch)
                                viewModel.closePanel()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = MediaFormatters.formatTime(ch.startMs),
                            color = if (current) palette.accent else palette.textSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(62.dp),
                        )
                        Text(
                            text = ch.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
