package org.dpplayer.android.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Razor-sharp MX Player style Checkbox (Canvas-drawn for exact MX proportions):
 *  - 20dp x 20dp square with 3dp corner radius inside a 36dp touch target
 *  - Unchecked: transparent fill + crisp 1.8dp #C4C8D0 border
 *  - Checked: solid MX Blue accent fill + crisp vector checkmark in deep dark navy
 *  - Zero bloated Material 3 pill/bubble styling
 */
@Composable
fun MxCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    val fillAlpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(130),
        label = "mxCheckFillAlpha",
    )
    val boxColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color(0xFF555A63)
            checked -> palette.accent
            else -> Color(0xFFC4C8D0)
        },
        animationSpec = tween(130),
        label = "mxCheckBoxColor",
    )

    Box(
        modifier = modifier
            .size(36.dp)
            .clickable(
                enabled = enabled,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val d = density
            val strokePx = 1.8f * d
            val halfStroke = strokePx / 2f
            val corner = CornerRadius(3f * d, 3f * d)

            // Filled MX Blue square when checked
            if (fillAlpha > 0.01f) {
                drawRoundRect(
                    color = boxColor.copy(alpha = fillAlpha),
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = corner,
                )
            }

            // Crisp square border when unchecked (and edge definition when checked)
            drawRoundRect(
                color = boxColor,
                topLeft = Offset(halfStroke, halfStroke),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = corner,
                style = Stroke(width = strokePx),
            )

            // Razor-sharp vector checkmark drawn directly on Canvas
            if (fillAlpha > 0.15f) {
                val w = size.width
                val h = size.height
                val tickPath = Path().apply {
                    moveTo(w * 0.24f, h * 0.52f)
                    lineTo(w * 0.43f, h * 0.71f)
                    lineTo(w * 0.78f, h * 0.31f)
                }
                drawPath(
                    path = tickPath,
                    color = (if (enabled) Color(0xFF0A1420) else Color(0xFF1F2227)).copy(alpha = fillAlpha),
                    style = Stroke(
                        width = 2.2f * d,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}


/**
 * Sleek MX-style single-value slider:
 * Clean 4dp rounded track, accent active fill, crisp circular thumb with subtle drag halo.
 */
@Composable
fun MxSleekSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    activeColor: Color = LocalMxPalette.current.accent,
    thumbColor: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    val localDensity = LocalDensity.current
    val padPx = with(localDensity) { 10.dp.toPx() }
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }

    val minV = valueRange.start
    val maxV = valueRange.endInclusive
    val span = (maxV - minV).takeIf { it > 0f } ?: 1f
    val fraction = ((value - minV) / span).coerceIn(0f, 1f)

    fun mapXToValue(x: Float): Float {
        val usable = (widthPx - padPx * 2f).coerceAtLeast(1f)
        val rawFrac = ((x - padPx) / usable).coerceIn(0f, 1f)
        val snappedFrac = if (steps > 0) {
            val segments = steps + 1
            (rawFrac * segments).roundToInt().toFloat() / segments.toFloat()
        } else {
            rawFrac
        }
        return (minV + snappedFrac * span).coerceIn(minV, maxV)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled, minV, maxV, steps) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    dragging = true
                    onValueChange(mapXToValue(down.position.x))
                    down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) {
                            dragging = false
                            ch.consume()
                            break
                        }
                        onValueChange(mapXToValue(ch.position.x))
                        ch.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val d = density
            val left = padPx
            val right = size.width - padPx
            val trackW = (right - left).coerceAtLeast(1f)
            val cy = size.height / 2f
            val trackH = 4f * d
            val halfH = trackH / 2f
            val cr = CornerRadius(halfH, halfH)
            val alpha = if (enabled) 1f else 0.38f

            drawRoundRect(
                color = Color(0x40FFFFFF).copy(alpha = 0.25f * alpha),
                topLeft = Offset(left, cy - halfH),
                size = Size(trackW, trackH),
                cornerRadius = cr,
            )

            val activeW = trackW * fraction
            if (activeW > 0f) {
                drawRoundRect(
                    color = activeColor.copy(alpha = alpha),
                    topLeft = Offset(left, cy - halfH),
                    size = Size(activeW, trackH),
                    cornerRadius = cr,
                )
            }

            if (steps in 1..10) {
                val segments = steps + 1
                for (i in 1 until segments) {
                    val tx = left + trackW * (i.toFloat() / segments.toFloat())
                    drawCircle(
                        color = Color(0x66FFFFFF).copy(alpha = 0.4f * alpha),
                        radius = 1.6f * d,
                        center = Offset(tx, cy),
                    )
                }
            }

            val cx = left + activeW
            if (dragging) {
                drawCircle(
                    color = activeColor.copy(alpha = 0.28f),
                    radius = 15f * d,
                    center = Offset(cx, cy),
                )
            }
            drawCircle(
                color = Color(0x33000000),
                radius = (if (dragging) 9.5f else 8.2f) * d,
                center = Offset(cx, cy + 1f * d),
            )
            drawCircle(
                color = thumbColor.copy(alpha = alpha),
                radius = (if (dragging) 9f else 7.5f) * d,
                center = Offset(cx, cy),
            )
        }
    }
}

/**
 * Sleek MX-style dual-thumb range slider (used for Cut Video start/end selection).
 */
@Composable
fun MxSleekRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    minGap: Float = 1f,
    activeColor: Color = LocalMxPalette.current.accent,
    modifier: Modifier = Modifier,
) {
    val localDensity = LocalDensity.current
    val padPx = with(localDensity) { 12.dp.toPx() }
    var widthPx by remember { mutableFloatStateOf(1f) }
    var activeThumb by remember { mutableIntStateOf(0) }

    val minV = valueRange.start
    val maxV = valueRange.endInclusive
    val span = (maxV - minV).takeIf { it > 0f } ?: 1f
    val startFrac = ((value.start - minV) / span).coerceIn(0f, 1f)
    val endFrac = ((value.endInclusive - minV) / span).coerceIn(startFrac, 1f)

    fun mapXToValue(x: Float): Float {
        val usable = (widthPx - padPx * 2f).coerceAtLeast(1f)
        val frac = ((x - padPx) / usable).coerceIn(0f, 1f)
        return (minV + frac * span).coerceIn(minV, maxV)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(minV, maxV, minGap, value) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val usable = (widthPx - padPx * 2f).coerceAtLeast(1f)
                    val startX = padPx + usable * startFrac
                    val endX = padPx + usable * endFrac
                    activeThumb = if (abs(down.position.x - startX) <= abs(down.position.x - endX)) 1 else 2
                    down.consume()

                    var curRange = value
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) {
                            activeThumb = 0
                            ch.consume()
                            break
                        }
                        val v = mapXToValue(ch.position.x)
                        curRange = if (activeThumb == 1) {
                            val clampedStart = v.coerceIn(minV, (curRange.endInclusive - minGap).coerceAtLeast(minV))
                            clampedStart..curRange.endInclusive
                        } else {
                            val clampedEnd = v.coerceIn((curRange.start + minGap).coerceAtMost(maxV), maxV)
                            curRange.start..clampedEnd
                        }
                        onValueChange(curRange)
                        ch.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val d = density
            val left = padPx
            val right = size.width - padPx
            val trackW = (right - left).coerceAtLeast(1f)
            val cy = size.height / 2f
            val trackH = 4f * d
            val halfH = trackH / 2f
            val cr = CornerRadius(halfH, halfH)

            drawRoundRect(
                color = Color(0x40FFFFFF),
                topLeft = Offset(left, cy - halfH),
                size = Size(trackW, trackH),
                cornerRadius = cr,
            )

            val sx = left + trackW * startFrac
            val ex = left + trackW * endFrac
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(sx, cy - halfH),
                size = Size((ex - sx).coerceAtLeast(1f), trackH),
                cornerRadius = cr,
            )

            listOf(sx to (activeThumb == 1), ex to (activeThumb == 2)).forEach { (tx, isHeld) ->
                if (isHeld) {
                    drawCircle(color = activeColor.copy(alpha = 0.28f), radius = 15f * d, center = Offset(tx, cy))
                }
                drawCircle(color = Color.White, radius = (if (isHeld) 9f else 7.5f) * d, center = Offset(tx, cy))
                drawCircle(color = activeColor, radius = 3f * d, center = Offset(tx, cy))
            }
        }
    }
}
