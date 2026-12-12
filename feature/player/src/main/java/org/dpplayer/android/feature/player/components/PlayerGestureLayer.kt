package org.dpplayer.android.feature.player.components

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.feature.player.GestureHudKind
import org.dpplayer.android.feature.player.PlayerHostCallbacks
import org.dpplayer.android.feature.player.PlayerUiState
import org.dpplayer.android.feature.player.PlayerViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Pure gesture zone & edge-guard geometry helpers (unit tested). */
object GestureZoneMath {

    fun isEdgeTouch(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        edgeLeftPx: Float,
        edgeRightPx: Float,
        edgeTopPx: Float,
        edgeBottomPx: Float,
    ): Boolean = x < edgeLeftPx || x > (width - edgeRightPx) || y < edgeTopPx || y > (height - edgeBottomPx)

    fun isInsideVerticalSwipeSafeBand(y: Float, height: Float): Boolean =
        y >= height * 0.15f && y <= height * 0.80f

    /** -1 = left 35%, 0 = center 30%, +1 = right 35% */
    fun tapZone(x: Float, width: Float): Int = when {
        width <= 0f -> 0
        x < width * 0.35f -> -1
        x > width * 0.65f -> 1
        else -> 0
    }
}

private enum class ActiveDragMode { NONE, BRIGHTNESS, VOLUME, SEEK, ZOOM }

/**
 * Full edge-guarded MX Player Gesture Surface:
 *  - Ignores touches starting in system gesture insets OR within edgeGuardDp (default 24dp) of any edge
 *  - Single tap toggles controls + system bars
 *  - Double tap left/right triggers cumulative -10s/+10s chain; center triggers play/pause
 *  - Vertical swipe left = brightness, vertical swipe right = volume, horizontal swipe = seek
 *  - Two-finger pinch = Custom zoom
 *  - Long-press hold (400ms) while playing = remembered 0.5x..4.0x speed pill + horizontal drag + haptics
 */
@Composable
fun PlayerGestureLayer(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
    modifier: Modifier = Modifier,
) {
    val latestState by rememberUpdatedState(state)
    val density = LocalDensity.current
    val layoutDir = LocalLayoutDirection.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()

    val sysGestures = WindowInsets.systemGestures
    val gestureLeftPx by rememberUpdatedState(sysGestures.getLeft(density, layoutDir).toFloat())
    val gestureRightPx by rememberUpdatedState(sysGestures.getRight(density, layoutDir).toFloat())
    val gestureTopPx by rememberUpdatedState(sysGestures.getTop(density).toFloat())
    val gestureBottomPx by rememberUpdatedState(sysGestures.getBottom(density).toFloat())

    var widthPx by remember { mutableFloatStateOf(1f) }
    var heightPx by remember { mutableFloatStateOf(1f) }

    val slopPx = with(density) { 10.dp.toPx() }
    val doubleTapSlopPx = with(density) { 48.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                widthPx = it.width.toFloat().coerceAtLeast(1f)
                heightPx = it.height.toFloat().coerceAtLeast(1f)
            }
            .pointerInput(viewModel) {
                var lastTapTimeMs = 0L
                var lastTapPos = Offset.Zero
                var pendingSingleTapJob: Job? = null

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val st = latestState
                    if (st.inPip || st.activePanel != null || st.scrub.filmstripExpanded) return@awaitEachGesture

                    val edgePx = with(density) { st.settings.edgeGuardDp.dp.toPx() }
                    val fromEdge = GestureZoneMath.isEdgeTouch(
                        x = down.position.x,
                        y = down.position.y,
                        width = widthPx,
                        height = heightPx,
                        edgeLeftPx = maxOf(edgePx, gestureLeftPx),
                        edgeRightPx = maxOf(edgePx, gestureRightPx),
                        edgeTopPx = maxOf(edgePx, gestureTopPx),
                        edgeBottomPx = maxOf(edgePx, gestureBottomPx),
                    )
                    if (fromEdge) {
                        // Reserve edge swipes for Android, but accept a stationary tap.
                        var tap = !st.locked
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size != 1 || event.changes.any {
                                    it.isConsumed || (it.position - down.position).getDistance() > slopPx
                                }) tap = false
                        } while (event.changes.any { it.pressed })
                        if (tap) viewModel.toggleControls()
                        return@awaitEachGesture
                    }

                    val downPos = down.position
                    var lastPos = downPos
                    var movedBeyondSlop = false
                    var hadMultiTouch = false
                    var dragMode = ActiveDragMode.NONE
                    var inLongPressSpeed = false
                    var lpAnchorX = downPos.x

                    var startBrightness = 0.5f
                    var startVolume = 0.5f
                    var startSeekPosMs = 0L
                    var seekTargetMs = 0L

                    // Schedule long-press 2x speed hold timer
                    var lpJob: Job? = if (!st.locked && st.settings.longPressSpeedEnabled && st.engine.isPlaying) {
                        scope.launch {
                            delay(st.settings.longPressHoldDelayMs)
                            if (!movedBeyondSlop && dragMode == ActiveDragMode.NONE) {
                                if (viewModel.startLongPressSpeed()) {
                                    inLongPressSpeed = true
                                    lpAnchorX = lastPos.x
                                    pendingSingleTapJob?.cancel()
                                    if (latestState.settings.hapticFeedback) {
                                        hostView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    }
                                }
                            }
                        }
                    } else null

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedChanges = event.changes.filter { it.pressed }

                            // All fingers lifted
                            if (pressedChanges.isEmpty()) {
                                lpJob?.cancel()
                                if (inLongPressSpeed) {
                                    viewModel.endLongPressSpeed()
                                } else if (hadMultiTouch || dragMode == ActiveDragMode.ZOOM) {
                                    viewModel.clearGestureHud(0L)
                                } else if (dragMode == ActiveDragMode.SEEK) {
                                    viewModel.bridge.seekTo(seekTargetMs)
                                    viewModel.clearGestureHud(450L)
                                } else if (dragMode == ActiveDragMode.BRIGHTNESS || dragMode == ActiveDragMode.VOLUME) {
                                    viewModel.clearGestureHud(500L)
                                } else if (!movedBeyondSlop && dragMode == ActiveDragMode.NONE) {
                                    // Tap / Double-tap / Cumulative chain detection
                                    val now = System.currentTimeMillis()
                                    val zone = GestureZoneMath.tapZone(downPos.x, widthPx)
                                    if (latestState.locked) {
                                        viewModel.showToast("Screen is locked")
                                    } else if (viewModel.isInDoubleTapChain(zone)) {
                                        pendingSingleTapJob?.cancel()
                                        viewModel.onDoubleTapZone(zone)
                                    } else if (
                                        latestState.settings.enableDoubleTap &&
                                        (now - lastTapTimeMs) <= 215L &&
                                        hypot((downPos.x - lastTapPos.x).toDouble(), (downPos.y - lastTapPos.y).toDouble()) <= doubleTapSlopPx
                                    ) {
                                        pendingSingleTapJob?.cancel()
                                        lastTapTimeMs = 0L
                                        viewModel.onDoubleTapZone(zone)
                                    } else {
                                        lastTapTimeMs = now
                                        lastTapPos = downPos
                                        if (latestState.settings.enableDoubleTap) {
                                            pendingSingleTapJob?.cancel()
                                            pendingSingleTapJob = scope.launch {
                                                delay(215L)
                                                viewModel.toggleControls()
                                            }
                                        } else {
                                            viewModel.toggleControls()
                                        }
                                    }
                                }
                                break
                            }

                            // Multi-touch Pinch-to-Zoom (strictly isolated from brightness, volume & seek)
                            if (pressedChanges.size >= 2 && !inLongPressSpeed) {
                                lpJob?.cancel()
                                pendingSingleTapJob?.cancel()
                                // Revert any accidental single-finger drag that fired milliseconds before 2nd finger landed
                                if (!hadMultiTouch) {
                                    when (dragMode) {
                                        ActiveDragMode.BRIGHTNESS -> host.onSetBrightness(startBrightness)
                                        ActiveDragMode.VOLUME -> host.onSetVolumeFraction(startVolume)
                                        ActiveDragMode.SEEK -> seekTargetMs = startSeekPosMs
                                        else -> Unit
                                    }
                                    if (dragMode != ActiveDragMode.NONE && dragMode != ActiveDragMode.ZOOM) {
                                        viewModel.clearGestureHud(0L)
                                    }
                                }
                                hadMultiTouch = true
                                movedBeyondSlop = true
                                val cur = latestState
                                if (!cur.locked && cur.settings.enablePinchZoom) {
                                    dragMode = ActiveDragMode.ZOOM
                                    val zoomFactor = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (abs(zoomFactor - 1f) > 0.004f || abs(pan.x) > 0.5f || abs(pan.y) > 0.5f) {
                                        viewModel.onPinchZoomAndPan(zoomFactor, pan.x, pan.y)
                                    }
                                }
                                pressedChanges.forEach { it.consume() }
                                continue
                            }

                            val primary = event.changes.firstOrNull { it.id == down.id } ?: pressedChanges.first()

                            // Once pinch started, ignore remaining 1-finger movement until ALL fingers are lifted
                            if (hadMultiTouch) {
                                primary.consume()
                                continue
                            }
                            val curPos = primary.position
                            lastPos = curPos

                            // While long-press speed overlay is active, ALL other gestures are disabled
                            if (inLongPressSpeed) {
                                val stepChanged = viewModel.updateLongPressSpeedDrag(curPos.x - lpAnchorX, widthPx)
                                if (stepChanged && latestState.settings.hapticFeedback) {
                                    hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                                primary.consume()
                                continue
                            }

                            val dxTotal = curPos.x - downPos.x
                            val dyTotal = curPos.y - downPos.y
                            if (!movedBeyondSlop && hypot(dxTotal.toDouble(), dyTotal.toDouble()) > slopPx) {
                                movedBeyondSlop = true
                                lpJob?.cancel()
                                pendingSingleTapJob?.cancel()
                                val cur = latestState
                                if (!cur.locked && GestureZoneMath.isInsideVerticalSwipeSafeBand(downPos.y, heightPx)) {
                                    dragMode = when {
                                        abs(dxTotal) > abs(dyTotal) && cur.settings.enableSeekGesture -> {
                                            startSeekPosMs = viewModel.bridge.progressState.value.positionMs
                                            seekTargetMs = startSeekPosMs
                                            ActiveDragMode.SEEK
                                        }
                                        abs(dyTotal) >= abs(dxTotal) && downPos.x < widthPx / 2f && cur.settings.enableBrightnessGesture -> {
                                            startBrightness = host.onGetBrightness()
                                            ActiveDragMode.BRIGHTNESS
                                        }
                                        abs(dyTotal) >= abs(dxTotal) && downPos.x >= widthPx / 2f && cur.settings.enableVolumeGesture -> {
                                            startVolume = host.onGetVolumeFraction()
                                            ActiveDragMode.VOLUME
                                        }
                                        else -> ActiveDragMode.NONE
                                    }
                                }
                            }

                            if (dragMode != ActiveDragMode.NONE) {
                                val sens = latestState.settings.gestureSensitivity
                                when (dragMode) {
                                    ActiveDragMode.BRIGHTNESS -> {
                                        val delta = (-dyTotal / (heightPx * 0.72f)) * sens
                                        val next = (startBrightness + delta).coerceIn(0.01f, 1.0f)
                                        host.onSetBrightness(next)
                                        val pct = (next * 100f).roundToInt()
                                        viewModel.showGestureHud(GestureHudKind.BRIGHTNESS, "Brightness", "$pct%", pct)
                                    }
                                    ActiveDragMode.VOLUME -> {
                                        val delta = (-dyTotal / (heightPx * 0.72f)) * sens
                                        val next = (startVolume + delta).coerceIn(0f, 1.0f)
                                        val pct = host.onSetVolumeFraction(next)
                                        if (latestState.engine.muted && pct > 0) viewModel.bridge.setMuted(false)
                                        viewModel.showGestureHud(GestureHudKind.VOLUME, "Volume", "$pct%", pct)
                                    }
                                    ActiveDragMode.SEEK -> {
                                        val dur = latestState.engine.durationMs
                                        if (dur > 0L) {
                                            val deltaMs = ((dxTotal / widthPx) * 90_000f * sens).toLong()
                                            seekTargetMs = (startSeekPosMs + deltaMs).coerceIn(0L, dur)
                                            val pct = ((seekTargetMs * 100L) / dur).toInt()
                                            viewModel.showGestureHud(
                                                GestureHudKind.SEEK,
                                                MediaFormatters.formatSignedDelta(seekTargetMs - startSeekPosMs),
                                                "[${MediaFormatters.formatTime(seekTargetMs)}]",
                                                pct,
                                            )
                                        }
                                    }
                                    else -> Unit
                                }
                                primary.consume()
                            }
                        }
                    } finally {
                        lpJob?.cancel()
                        if (inLongPressSpeed) viewModel.endLongPressSpeed()
                    }
                }
            },
    )
}
