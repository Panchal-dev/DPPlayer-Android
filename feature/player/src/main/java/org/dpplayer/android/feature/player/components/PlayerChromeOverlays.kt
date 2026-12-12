package org.dpplayer.android.feature.player.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.BoxWithConstraints
import org.dpplayer.android.core.model.PlayerControl
import org.dpplayer.android.core.designsystem.PlacedControl
import org.dpplayer.android.core.designsystem.MxSpeedOverlayPill
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dpplayer.android.core.data.thumbs.ThumbnailEngine
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.designsystem.MxMarkedSeekBar
import org.dpplayer.android.core.designsystem.SeekBarMark
import org.dpplayer.android.core.model.LoopMode
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.PlayerAction
import org.dpplayer.android.feature.player.DoubleTapFeedback
import org.dpplayer.android.feature.player.GestureHudKind
import org.dpplayer.android.feature.player.GestureHudState
import org.dpplayer.android.feature.player.PlayerHostCallbacks
import org.dpplayer.android.feature.player.PlayerPanel
import org.dpplayer.android.feature.player.PlayerUiState
import org.dpplayer.android.feature.player.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * MX Top Bar + Quick Chip Row / Full Expanded Tool Row (mx_03, mx_19, mx_20, mx_22, mx_23).
 */
@Composable
fun PlayerTopChrome(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
    topInsetPadding: Dp,
    startInsetPadding: Dp,
    endInsetPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.topScrimBrush)
            .padding(
                top = topInsetPadding + 4.dp,
                start = startInsetPadding + 6.dp,
                end = endInsetPadding + 6.dp,
                bottom = 14.dp,
            ),
    ) {
        // Row 1: Back | Title | Smart Enhance ✨ | Audio ♪ | Subtitle CC | Decoder HW/HW+/SW | More ⋮
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlSlot(PlayerControl.BACK, 48.dp, state, viewModel, host)
            Text(
                text = state.engine.currentTitle.ifBlank { "DP Player" },
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable { viewModel.openPanel(PlayerPanel.Information) }
                    .padding(horizontal = 4.dp),
            )
            if (state.settings.showSmartEnhanceIcon && !state.engine.isMusic) {
                ControlSlot(PlayerControl.ENHANCE, 48.dp, state, viewModel, host)
            }
            ControlSlot(PlayerControl.AUDIO, 48.dp, state, viewModel, host)
            if (!state.engine.isMusic) {
                ControlSlot(PlayerControl.SUBTITLES, 48.dp, state, viewModel, host)
            }
            if (state.settings.showDecoderBadge) {
                ControlSlot(PlayerControl.DECODER, 58.dp, state, viewModel, host)
            }
            ControlSlot(PlayerControl.MORE, 48.dp, state, viewModel, host)
        }

        // Row 2: Quick Chip Row (short) or Full 15-Tool Scrollable Row (expanded)
        if (!state.engine.isMusic && state.settings.showQuickChips) {
            val actions = state.settings.orderedVisibleActions(expanded = state.chipRowExpanded)
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(if (state.chipRowExpanded) 8.dp else 10.dp),
            ) {
                actions.forEach { action ->
                    if (action.name in state.settings.controlLayout) {
                        Spacer(Modifier.width(if (state.chipRowExpanded) 64.dp else 44.dp))
                        return@forEach
                    }
                    PlayerChipItem(
                        action = action,
                        expanded = state.chipRowExpanded,
                        state = state,
                        onClick = {
                            viewModel.performAction(
                                action = action,
                                onScreenshot = host::onTakeScreenshot,
                                onOrientationCycle = { mode ->
                                    host.onApplyOrientation(
                                        mode,
                                        state.engine.videoWidth,
                                        state.engine.videoHeight,
                                        state.engine.isMusic,
                                    )
                                },
                            )
                        },
                    )
                }
                // Expand / Collapse chevron chip (›)
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.chipBg)
                        .clickable(onClick = viewModel::toggleChipRowExpanded),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MxIcons.ChevronRight,
                        contentDescription = if (state.chipRowExpanded) "Collapse tools" else "Expand tools",
                        tint = Color.White,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(if (state.chipRowExpanded) 180f else 0f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerChipItem(
    action: PlayerAction,
    expanded: Boolean,
    state: PlayerUiState,
    onClick: () -> Unit,
) {
    val palette = LocalMxPalette.current
    val active = when (action) {
        PlayerAction.NIGHT -> state.nightMode
        PlayerAction.AB_REPEAT -> state.abPointA >= 0L
        PlayerAction.LOOP -> state.engine.loopMode != LoopMode.OFF
        PlayerAction.SHUFFLE -> state.engine.shuffleEnabled
        PlayerAction.MIRROR -> state.mirror
        PlayerAction.VFLIP -> state.verticalFlip
        PlayerAction.MUTE -> state.engine.muted
        PlayerAction.BG_PLAY -> state.settings.backgroundPlayEnabled
        PlayerAction.SLEEP -> state.sleepTimer.active
        PlayerAction.EQUALIZER -> state.audioFx.eqEnabled
        PlayerAction.SPEED -> state.engine.speed != 1.0f
        else -> false
    }

    val isBgActive = action == PlayerAction.BG_PLAY && active
    val noCircle = expanded && action == PlayerAction.NIGHT
    val iconTint = when {
        isBgActive -> palette.chipActiveIcon
        active -> palette.accent
        else -> Color.White
    }

    Column(
        modifier = Modifier
            .width(if (expanded) 64.dp else 44.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    when {
                        noCircle -> Color.Transparent
                        isBgActive -> palette.chipActiveBg
                        else -> palette.chipBg
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (action == PlayerAction.SPEED) {
                Text(
                    text = MediaFormatters.formatSpeedChip(state.engine.speed),
                    color = if (active) palette.accent else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                Icon(
                    imageVector = MxIcons.forAction(action, state.engine.loopMode, state.engine.muted),
                    contentDescription = action.label,
                    tint = iconTint,
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(if (action == PlayerAction.VFLIP) 90f else 0f),
                )
            }

            if (action == PlayerAction.AUDIO_FX && !state.settings.fxBadgeSeen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(palette.badgeRed),
                )
            }
        }
        if (expanded) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = action.label,
                color = Color.White,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                lineHeight = 13.sp,
            )
        }
    }
}

/**
 * MX Bottom Controls: Thin Marked Seekbar + Transport Row (Lock | Prev | Play/Pause | Next | Aspect | PiP).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerBottomChrome(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
    bottomInsetPadding: Dp,
    startInsetPadding: Dp,
    endInsetPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    val clock by viewModel.bridge.progressState.collectAsStateWithLifecycle()
    val dur = if (clock.durationMs > 0L) clock.durationMs else state.engine.durationMs
    val pos = if (state.scrub.active) state.scrub.positionMs else clock.positionMs
    val progress = if (dur > 0L) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val buffered = if (dur > 0L) (clock.bufferedPositionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f

    val marks = remember(dur, state.abPointA, state.abPointB, state.bookmarks, state.engine.chapters) {
        if (dur <= 0L) emptyList()
        else buildList {
            state.engine.chapters.forEach { ch ->
                if (ch.startMs > 0L) add(SeekBarMark(ch.startMs.toFloat() / dur, isAbRepeat = false, isChapter = true))
            }
            if (state.abPointA >= 0L) add(SeekBarMark(state.abPointA.toFloat() / dur, isAbRepeat = true))
            if (state.abPointB >= 0L) add(SeekBarMark(state.abPointB.toFloat() / dur, isAbRepeat = true))
            state.bookmarks.forEach { add(SeekBarMark(it.positionMs.toFloat() / dur, isAbRepeat = false)) }
        }
    }
    val activeChapter = remember(state.engine.chapters, pos) {
        state.engine.chapters.lastOrNull { it.startMs <= pos + 500L }
    }
    val isIntroChapter = remember(activeChapter) {
        val t = activeChapter?.title?.lowercase().orEmpty()
        t.contains("intro") || t.contains("opening") || t.contains("recap") || t.contains("credits")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.bottomScrimBrush)
            .padding(
                start = startInsetPadding + 12.dp,
                end = endInsetPadding + 12.dp,
                top = 8.dp,
                bottom = bottomInsetPadding + 6.dp,
            ),
    ) {
        // Optional Chapter indicator + Skip Intro pill when embedded chapters exist
        if (activeChapter != null || state.engine.chapters.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (activeChapter != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { viewModel.openPanel(PlayerPanel.Chapters) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MxIcons.Chapters, contentDescription = "Chapters", tint = palette.accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = activeChapter.title,
                            color = Color(0xFFE5E7EB),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                if (isIntroChapter) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xCC1E293B))
                            .clickable(onClick = viewModel::skipIntroOrNextChapter)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("Skip Intro", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Row 1: Current time | Thin Marked Seekbar | Remaining / Total time (tap to toggle)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = MediaFormatters.formatTime(pos),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            MxMarkedSeekBar(
                progress = progress,
                buffered = buffered,
                marks = marks,
                trackHeightDp = state.settings.seekbarThicknessDp,
                thumbSizeDp = state.settings.seekbarThumbDp,
                swipeUpEnabled = state.settings.enableSwipeUpFilmstrip && !state.engine.isMusic && dur > 0L,
                onScrubStart = viewModel::onSeekScrubStart,
                onScrubMove = viewModel::onSeekScrubMove,
                onSwipeUpToFilmstrip = viewModel::onPromoteToFilmstrip,
                onScrubEnd = viewModel::onSeekScrubEnd,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
            )
            Text(
                text = if (state.settings.showRemainingTime && dur > 0L) {
                    MediaFormatters.formatRemaining(pos, dur)
                } else {
                    MediaFormatters.formatTime(dur)
                },
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = viewModel::toggleRemainingTime)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

        // Row 2: Lock | Prev (hold=rew) | Play/Pause | Next (hold=ff) | Aspect (tap=cycle, hold=dialog) | PiP
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ControlSlot(PlayerControl.LOCK, 48.dp, state, viewModel, host)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                ControlSlot(PlayerControl.PREVIOUS, 44.dp, state, viewModel, host)
                ControlSlot(PlayerControl.PLAY, 52.dp, state, viewModel, host)
                ControlSlot(PlayerControl.NEXT, 44.dp, state, viewModel, host)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!state.engine.isMusic) {
                    ControlSlot(PlayerControl.ZOOM, 44.dp, state, viewModel, host)
                    ControlSlot(PlayerControl.PIP, 48.dp, state, viewModel, host)
                } else {
                    Spacer(Modifier.width(44.dp))
                }
            }
        }
    }
}

@Composable
private fun HoldSeekTransportButton(
    icon: ImageVector,
    contentDescription: String,
    onTap: () -> Unit,
    onHoldStep: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var didHold = false
                    val job = scope.launch {
                        delay(420L)
                        didHold = true
                        while (true) {
                            onHoldStep()
                            delay(280L)
                        }
                    }
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.none { it.pressed }) {
                            job.cancel()
                            if (!didHold) onTap()
                            break
                        }
                    }
                    down.consume()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(28.dp))
    }
}

/** Exact MX Lock Mode single closed padlock icon top-left (mx_09). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LockPadlockButton(
    longPressToUnlock: Boolean,
    topInsetPadding: Dp,
    startInsetPadding: Dp,
    onUnlock: () -> Unit,
    onHoldHint: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(top = topInsetPadding + 12.dp, start = startInsetPadding + 16.dp)
            .size(46.dp)
            .clip(CircleShape)
            .background(Color(0x99141414))
            .combinedClickable(
                onClick = { if (longPressToUnlock) onHoldHint() else onUnlock() },
                onLongClick = onUnlock,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(MxIcons.LockClosed, contentDescription = "Unlock screen", tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

/** Music-style player screen with embedded album art & radial gradient backdrop. */
@Composable
fun MusicModeOverlay(
    uri: String?,
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
) {
    val thumbEngine: ThumbnailEngine = koinInject()
    var artBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri) {
        artBitmap = if (uri.isNullOrBlank()) null else thumbEngine.loadAudioArt(uri, maxPx = 720)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1B2A44), Color(0xFF11161E), Color(0xFF0B0E12)),
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF1E3A5F)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = artBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Album art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(MxIcons.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(72.dp))
                }
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = title.ifBlank { "Audio" },
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = artist,
                    color = Color(0xFFB3B3B3),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * MX-exact Gesture HUDs:
 *  - BRIGHTNESS (controlled from left half swipe) -> Slim vertical translucent bar on RIGHT edge (image_c75fa3.jpg)
 *  - VOLUME (controlled from right half swipe)    -> Slim vertical translucent bar on LEFT edge (mirror of brightness)
 *  - SEEK (horizontal swipe)                      -> Crisp centered seek delta + target timestamp
 */
@Composable
fun CenterGestureHud(
    hud: GestureHudState?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    AnimatedVisibility(
        visible = hud != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize(),
    ) {
        val h = hud ?: return@AnimatedVisibility
        Box(modifier = Modifier.fillMaxSize()) {
            when (h.kind) {
                GestureHudKind.BRIGHTNESS -> {
                    MxVerticalLevelIndicator(
                        percent = h.percent ?: 0,
                        icon = MxIcons.Brightness,
                        accentColor = palette.actionColor,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 26.dp),
                    )
                }
                GestureHudKind.VOLUME -> {
                    val pct = h.percent ?: 0
                    MxVerticalLevelIndicator(
                        percent = pct,
                        icon = if (pct == 0) MxIcons.VolumeOff else MxIcons.VolumeUp,
                        accentColor = palette.actionColor,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 26.dp),
                    )
                }
                GestureHudKind.SEEK -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xB8000000))
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(text = h.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        if (h.subtitle.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(text = h.subtitle, color = palette.textSecondary, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

/** Exact MX Player slim vertical pill bar: percentage top, blue vertical fill bar middle, crisp icon bottom. */
@Composable
private fun MxVerticalLevelIndicator(
    percent: Int,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = percent.coerceIn(0, 100)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0x66000000))
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "$clamped%",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Canvas(
            modifier = Modifier
                .width(5.dp)
                .height(132.dp),
        ) {
            val r = CornerRadius(size.width / 2f, size.width / 2f)
            // Background track
            drawRoundRect(
                color = Color(0x55FFFFFF),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = r,
            )
            // Filled level rising from bottom to top
            val fillH = size.height * (clamped / 100f)
            if (fillH > 0f) {
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(0f, size.height - fillH),
                    size = Size(size.width, fillH),
                    cornerRadius = r,
                )
            }
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Exact MX Player Double-Tap ±10s Overlay (image_bd5f1c.jpg & image_bd5f1d.jpg):
 * Large soft translucent dark curved semicircle arc hugging the left or right screen edge,
 * with crisp compact double-arrows (⏪/⏩) and clean "10s" text directly below (no square box!).
 */
@Composable
fun DoubleTapSeekHud(
    feedback: DoubleTapFeedback?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = feedback != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize(),
    ) {
        val fb = feedback ?: return@AnimatedVisibility
        val isLeft = fb.side < 0

        Box(modifier = Modifier.fillMaxSize()) {
            // Soft curved semicircle ripple arc hugging the tapped edge
            Canvas(
                modifier = Modifier
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.32f),
            ) {
                val w = size.width
                val h = size.height
                val path = Path().apply {
                    if (isLeft) {
                        moveTo(0f, 0f)
                        lineTo(w * 0.58f, 0f)
                        quadraticTo(w * 1.18f, h * 0.5f, w * 0.58f, h)
                        lineTo(0f, h)
                        close()
                    } else {
                        moveTo(w, 0f)
                        lineTo(w * 0.42f, 0f)
                        quadraticTo(-w * 0.18f, h * 0.5f, w * 0.42f, h)
                        lineTo(w, h)
                        close()
                    }
                }
                drawPath(path = path, color = Color(0x5A000000))
            }

            // Crisp compact double-arrows + seconds label centered inside the curved zone
            Column(
                modifier = Modifier
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxWidth(0.28f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = if (isLeft) MxIcons.FastRewind else MxIcons.FastForward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${fb.totalSeconds}s",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun ControlSlot(id: PlayerControl, width: Dp, state: PlayerUiState, viewModel: PlayerViewModel, host: PlayerHostCallbacks) {
    if (!state.engine.isMusic && id.name in state.settings.controlLayout) Spacer(Modifier.size(width, 48.dp))
    else ControlContent(id, state, viewModel, host)
}

@Composable
fun CustomControls(state: PlayerUiState, viewModel: PlayerViewModel, host: PlayerHostCallbacks, modifier: Modifier) {
    if (state.settings.controlLayout.isEmpty() || state.engine.isMusic || state.inPip || state.locked) return
    val visible = state.controlsVisible && !state.scrub.filmstripExpanded
    val opacity by androidx.compose.animation.core.animateFloatAsState(
        if (visible) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(if (visible) 180 else 200),
        label = "Player controls",
    )
    BoxWithConstraints(modifier) {
        PlayerControl.entries.forEach { id ->
            val placement = state.settings.controlLayout[id.name] ?: return@forEach
            if (!placement.enabled) return@forEach
            if (id == PlayerControl.HOLD) {
                if (state.longPressSpeedActive) PlacedControl(id, placement) {
                    MxSpeedOverlayPill(true, state.longPressSpeedValue, compact = state.compactSpeed)
                }
            } else if (opacity > 0f) {
                PlacedControl(id, placement.copy(opacity = placement.opacity * opacity)) { ControlContent(id, state, viewModel, host) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ControlContent(id: PlayerControl, state: PlayerUiState, viewModel: PlayerViewModel, host: PlayerHostCallbacks) {
    val palette = LocalMxPalette.current
    when (id) {
        PlayerControl.PIP -> {
            IconButton(onClick = host::onEnterPip) {
                Icon(MxIcons.Pip, contentDescription = "Picture-in-picture", tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
        PlayerControl.ZOOM -> {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = viewModel::cycleZoomMode,
                        onLongClick = { viewModel.openPanel(PlayerPanel.Zoom) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MxIcons.forZoom(state.zoomMode),
                    contentDescription = "Aspect ratio",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        PlayerControl.NEXT -> {
            HoldSeekTransportButton(
                icon = MxIcons.SkipNext,
                contentDescription = "Next / Hold to fast-forward",
                onTap = viewModel::skipNext,
                onHoldStep = { viewModel.bridge.seekBy(5_000L) },
            )
        }
        PlayerControl.PLAY -> {
            IconButton(
                onClick = viewModel::togglePlayPause,
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    imageVector = if (state.engine.isPlaying) MxIcons.Pause else MxIcons.Play,
                    contentDescription = if (state.engine.isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        PlayerControl.PREVIOUS -> {
            HoldSeekTransportButton(
                icon = MxIcons.SkipPrev,
                contentDescription = "Previous / Hold to rewind",
                onTap = viewModel::skipPrevious,
                onHoldStep = { viewModel.bridge.seekBy(-5_000L) },
            )
        }
        PlayerControl.LOCK -> {
            IconButton(onClick = { viewModel.setLocked(true) }) {
                Icon(MxIcons.LockOpen, contentDescription = "Lock screen", tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
        PlayerControl.MORE -> {
            IconButton(onClick = { viewModel.openPanel(PlayerPanel.More) }) {
                Icon(MxIcons.MoreVert, contentDescription = "More", tint = Color.White)
            }
        }
        PlayerControl.DECODER -> {
            Text(
                text = state.engine.activeDecoderBadge,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { viewModel.openPanel(PlayerPanel.Decoder) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        PlayerControl.SUBTITLES -> {
            IconButton(onClick = { viewModel.openPanel(PlayerPanel.Subtitles) }) {
                Icon(MxIcons.Subtitles, contentDescription = "Subtitles", tint = Color.White)
            }
        }
        PlayerControl.AUDIO -> {
            IconButton(onClick = { viewModel.openPanel(PlayerPanel.AudioTrack) }) {
                Icon(MxIcons.MusicNote, contentDescription = "Audio track", tint = Color.White)
            }
        }
        PlayerControl.ENHANCE -> {
            IconButton(onClick = viewModel::toggleSmartEnhance) {
                Icon(
                    imageVector = MxIcons.SmartEnhance,
                    contentDescription = "Smart Enhance",
                    tint = if (state.settings.smartEnhanceEnabled) palette.accent else Color.White,
                )
            }
        }
        PlayerControl.BACK -> {
            IconButton(onClick = host::onClosePlayer) {
                Icon(MxIcons.Back, contentDescription = "Back", tint = Color.White)
            }
        }
        PlayerControl.HOLD -> Unit
        else -> {
            val action = PlayerAction.valueOf(id.name)
            PlayerChipItem(action = action, expanded = false, state = state, onClick = {
                viewModel.performAction(action, host::onTakeScreenshot) { mode ->
                    host.onApplyOrientation(mode, state.engine.videoWidth, state.engine.videoHeight, state.engine.isMusic)
                }
            })
        }
    }
}
