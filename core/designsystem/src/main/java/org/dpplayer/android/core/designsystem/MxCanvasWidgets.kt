package org.dpplayer.android.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dpplayer.android.core.model.MediaFormatters
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Marker rendered on the MX thin seekbar (A-B repeat bar or white bookmark dot). */
data class SeekBarMark(
    val fraction: Float,
    val isAbRepeat: Boolean,
    val isChapter: Boolean = false,
)

/**
 * Pixel-accurate MX Player thin seekbar (default 2dp track, 12dp thumb, 48dp touch area).
 * Also supports YouTube-style swipe-up while dragging to expand the Filmstrip Timeline!
 */
@Composable
fun MxMarkedSeekBar(
    progress: Float,
    buffered: Float,
    marks: List<SeekBarMark>,
    trackHeightDp: Float = 2f,
    thumbSizeDp: Float = 12f,
    swipeUpEnabled: Boolean = true,
    onScrubStart: (fraction: Float, thumbX: Float) -> Unit,
    onScrubMove: (fraction: Float, thumbX: Float) -> Unit,
    onSwipeUpToFilmstrip: () -> Unit,
    onScrubEnd: (fraction: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    val localDensity = LocalDensity.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val swipeUpThresholdPx = with(localDensity) { 38.dp.toPx() }
    val horizontalPadPx = with(localDensity) { 10.dp.toPx() }

    val displayProgress = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(48.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(swipeUpEnabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val usable = (widthPx - horizontalPadPx * 2f).coerceAtLeast(1f)
                    val startFrac = ((down.position.x - horizontalPadPx) / usable).coerceIn(0f, 1f)
                    val downY = down.position.y
                    var promotedToFilmstrip = false
                    isDragging = true
                    dragFraction = startFrac
                    onScrubStart(startFrac, down.position.x)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            isDragging = false
                            if (!promotedToFilmstrip) {
                                onScrubEnd(dragFraction)
                            }
                            break
                        }
                        val frac = ((change.position.x - horizontalPadPx) / usable).coerceIn(0f, 1f)
                        dragFraction = frac
                        val dyUp = downY - change.position.y
                        if (swipeUpEnabled && !promotedToFilmstrip && dyUp >= swipeUpThresholdPx) {
                            promotedToFilmstrip = true
                            onSwipeUpToFilmstrip()
                        } else if (!promotedToFilmstrip) {
                            onScrubMove(frac, change.position.x)
                        }
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = horizontalPadPx
            val right = size.width - horizontalPadPx
            val trackW = (right - left).coerceAtLeast(1f)
            val cy = size.height / 2f
            val halfH = with(localDensity) { (trackHeightDp.coerceIn(1.5f, 6f) / 2f).dp.toPx() }
            val radius = CornerRadius(halfH, halfH)

            // Inactive track
            drawRoundRect(
                color = Color(0x66FFFFFF),
                topLeft = Offset(left, cy - halfH),
                size = Size(trackW, halfH * 2f),
                cornerRadius = radius,
            )
            // Buffered segment
            val bufW = trackW * buffered.coerceIn(0f, 1f)
            if (bufW > 0f) {
                drawRoundRect(
                    color = Color(0x88FFFFFF),
                    topLeft = Offset(left, cy - halfH),
                    size = Size(bufW, halfH * 2f),
                    cornerRadius = radius,
                )
            }
            // Played segment
            val playedW = trackW * displayProgress
            if (playedW > 0f) {
                drawRoundRect(
                    color = palette.accent,
                    topLeft = Offset(left, cy - halfH),
                    size = Size(playedW, halfH * 2f),
                    cornerRadius = radius,
                )
            }
            // A-B repeat vertical bars & bookmark dots
            val dp1 = with(localDensity) { 1.dp.toPx() }
            marks.forEach { m ->
                val mx = left + trackW * m.fraction.coerceIn(0f, 1f)
                when {
                    m.isAbRepeat -> drawRect(
                        color = palette.accent,
                        topLeft = Offset(mx - 1.5f * dp1, cy - 8f * dp1),
                        size = Size(3f * dp1, 16f * dp1),
                    )
                    m.isChapter -> drawRect(
                        color = Color(0xCCFFD54F),
                        topLeft = Offset(mx - 1f * dp1, cy - 5f * dp1),
                        size = Size(2f * dp1, 10f * dp1),
                    )
                    else -> drawCircle(
                        color = Color.White,
                        radius = 2.5f * dp1,
                        center = Offset(mx, cy - 9f * dp1),
                    )
                }
            }
            // Thumb (grows slightly while actively dragging)
            val thumbR = with(localDensity) {
                val base = thumbSizeDp.coerceIn(8f, 22f) / 2f
                (if (isDragging) base * 1.35f else base).dp.toPx()
            }
            drawCircle(
                color = palette.accent,
                radius = thumbR,
                center = Offset(left + playedW, cy),
            )
        }
    }
}

@Composable
fun MxSpeedOverlayPill(
    visible: Boolean,
    speed: Float,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    AnimatedVisibility(visible, modifier = modifier, enter = fadeIn(tween(100)), exit = fadeOut(tween(100))) {
        val collapse by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (compact) 1f else 0f, animationSpec = tween(160), label = "Speed bar"
        )
        val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
        } }
        val label = remember(speed) { MediaFormatters.formatSpeedStep(speed) + " Speed Playing" }
        val activeColor = LocalMxPalette.current.accent
        val ticks = remember { listOf("0.25x", "0.5x", "1.0x", "1.5x", "2.0x", "2.5x", "3.0x", "4.0x") }
        Canvas(Modifier.size(350.dp, 60.dp)) {
            val d = minOf(size.width / 350f, size.height / 60f)
            val k = collapse
            val mid = center
            val w = (350f - 160f * k) * d
            val h = (60f - 24f * k) * d
            drawRoundRect(Color(0xAC000000), Offset(mid.x - w/2, mid.y - h/2), Size(w,h), CornerRadius(h/2))
            val index = when {
                speed <= .25f -> 0f
                speed > 3f -> 6f + speed - 3f
                else -> speed * 2f
            }
            fun x(i: Float) = mid.x + (i - 3.5f) * 35f * d
            if (k < .5f) {
                val alpha = 1f - 2f*k
                drawLine(Color.White.copy(alpha * .38f), Offset(x(0f), mid.y), Offset(x(7f), mid.y), 4*d, StrokeCap.Round)
                ticks.forEachIndexed { i, text ->
                    val endpoint = i == 0 || i == 7
                    val color = if (index == i.toFloat()) activeColor else Color.White
                    if (!endpoint) drawCircle(color.copy(alpha), 2*d, Offset(x(i.toFloat()),mid.y))
                    paint.color = color.copy(alpha).toArgb()
                    paint.textSize = (if (endpoint) 11f else 9f) * d
                    val tx = if (endpoint) mid.x + (if (i == 0) -147 else 150)*d else x(i.toFloat())
                    drawContext.canvas.nativeCanvas.drawText(text, tx, mid.y + (if (endpoint) 4 else -12)*d, paint)
                }
                drawCircle(activeColor.copy(alpha), 4.3f*d, Offset(x(index),mid.y))
            }
            val font = (9f + 7f*k)*d
            val cy = mid.y + 16*d*(1-k)
            paint.color = android.graphics.Color.WHITE
            paint.textSize = font
            val textX = mid.x + font * .78f
            drawContext.canvas.nativeCanvas.drawText(label,textX,cy-(paint.ascent()+paint.descent())/2,paint)
            val start = textX - paint.measureText(label)/2 - font*1.43f
            repeat(2) { i ->
                val left = start + i * font*.43f
                drawPath(Path().apply {
                    moveTo(left,cy-font*.31f)
                    lineTo(left+font*.47f,cy)
                    lineTo(left,cy+font*.31f)
                    close()
                }, Color.White.copy(if (i == 0) .45f else .95f))
            }
        }
    }
}

/**
 * MX Equalizer vertical slider (-15..+15 dB).
 */
@Composable
fun MxVerticalEqSlider(
    valueDb: Int,
    minDb: Int = -15,
    maxDb: Int = 15,
    enabled: Boolean = true,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    var heightPx by remember { mutableFloatStateOf(1f) }
    val localDensity = LocalDensity.current
    val padPx = with(localDensity) { 12.dp.toPx() }

    Canvas(
        modifier = modifier
            .width(44.dp)
            .height(164.dp)
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled, minDb, maxDb) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        val usable = (heightPx - 2f * padPx).coerceAtLeast(1f)
                        val frac = 1f - ((offset.y - padPx) / usable).coerceIn(0f, 1f)
                        onValueChange((minDb + frac * (maxDb - minDb)).roundToInt())
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val usable = (heightPx - 2f * padPx).coerceAtLeast(1f)
                        val frac = 1f - ((change.position.y - padPx) / usable).coerceIn(0f, 1f)
                        onValueChange((minDb + frac * (maxDb - minDb)).roundToInt())
                    },
                )
            },
    ) {
        val cx = size.width / 2f
        val usableH = (size.height - 2f * padPx).coerceAtLeast(1f)
        val clamped = valueDb.coerceIn(minDb, maxDb)
        val thumbY = padPx + (maxDb - clamped).toFloat() / (maxDb - minDb).coerceAtLeast(1) * usableH
        val zeroY = padPx + usableH / 2f
        val alpha = if (enabled) 1f else 0.35f

        drawLine(
            color = Color(0xFF2B3F66).copy(alpha = alpha),
            start = Offset(cx, padPx),
            end = Offset(cx, padPx + usableH),
            strokeWidth = 3f * density,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = palette.accent.copy(alpha = alpha),
            start = Offset(cx, zeroY),
            end = Offset(cx, thumbY),
            strokeWidth = 3f * density,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = palette.accent.copy(alpha = alpha),
            radius = 8.5f * density,
            center = Offset(cx, thumbY),
        )
    }
}

/**
 * MX Equalizer Page B circular rotary knob (Bass Boost / Virtualizer, 0..100%).
 */
@Composable
fun MxCircularKnob(
    valuePct: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    val clamped = valuePct.coerceIn(0, 100)
    var boxSize by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = modifier
            .size(116.dp)
            .onSizeChanged { boxSize = minOf(it.width, it.height).toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val cx = boxSize / 2f
                    val cy = boxSize / 2f
                    var deg = Math.toDegrees(atan2((change.position.y - cy).toDouble(), (change.position.x - cx).toDouble())) - 135.0
                    if (deg < 0.0) deg += 360.0
                    if (deg > 270.0) deg = if (deg - 270.0 < 360.0 - deg) 270.0 else 0.0
                    onValueChange((deg / 270.0 * 100.0).roundToInt().coerceIn(0, 100))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = 6f * density
            val r = minOf(size.width, size.height) / 2f - 10f * density
            val topLeft = Offset(size.width / 2f - r, size.height / 2f - r)
            val arcSize = Size(r * 2f, r * 2f)

            drawCircle(
                color = palette.actionColor.copy(alpha = 0.25f),
                radius = r,
            )
            drawArc(
                color = Color(0x33FFFFFF),
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            drawArc(
                color = palette.actionColor,
                startAngle = 135f,
                sweepAngle = 270f * clamped / 100f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            val rad = (135.0 + 270.0 * clamped / 100.0) * PI / 180.0
            val hx = size.width / 2f + (r * cos(rad)).toFloat()
            val hy = size.height / 2f + (r * sin(rad)).toFloat()
            drawCircle(color = Color.White, radius = 8f * density, center = Offset(hx, hy))
        }
        Text(
            text = "$clamped%",
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * DP Player notification with the shared flame mark.
 */
@Composable
fun MxToastPill(
    message: String?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(200)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(palette.toastBg)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DpBrandMark(Modifier.size(24.dp))
            Text(
                text = message.orEmpty(),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * Big white bold outlined text in center of video (FIT TO SCREEN / STRETCH / CROP / 100%).
 */
@Composable
fun MxBigCenterLabel(
    text: String?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !text.isNullOrBlank(),
        enter = fadeIn(tween(100)),
        exit = fadeOut(tween(220)),
        modifier = modifier,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
        ) {
            val label = text.orEmpty()
            val d = density
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val strokePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 6f * d
                    color = 0xCC000000.toInt()
                    textSize = 44f * d
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                val fillPaint = android.graphics.Paint(strokePaint).apply {
                    style = android.graphics.Paint.Style.FILL
                    color = android.graphics.Color.WHITE
                }
                val y = size.height / 2f + 16f * d
                nc.drawText(label, size.width / 2f, y, strokePaint)
                nc.drawText(label, size.width / 2f, y, fillPaint)
            }
        }
    }
}

/**
 * MX Smart Enhance concentric dotted ring overlay (mx_24).
 */
@Composable
fun MxSmartEnhanceOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "enhance")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "ringAngle",
    )
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(250)),
        modifier = modifier,
    ) {
        Box(modifier = Modifier.size(168.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val rings = listOf(0.55f to 16, 0.70f to 22, 0.85f to 28, 1.0f to 34)
                val maxR = size.minDimension / 2f - 4f * density
                rings.forEachIndexed { idx, (frac, count) ->
                    val r = maxR * frac
                    val rot = if (idx % 2 == 0) angle else -angle
                    for (i in 0 until count) {
                        val rad = ((360f * i / count) + rot) * PI / 180.0
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f - idx * 0.14f),
                            radius = (2.4f - idx * 0.3f) * density,
                            center = Offset(cx + (r * cos(rad)).toFloat(), cy + (r * sin(rad)).toFloat()),
                        )
                    }
                }
            }
            Icon(
                imageVector = MxIcons.SmartEnhance,
                contentDescription = "Smart Enhance",
                tint = Color.White,
                modifier = Modifier.size(44.dp),
            )
        }
    }
}

/**
 * MX Player flat wide folder silhouette (no rounded box background, matching feedback_5).
 * Supports inner context glyph (Camera/Movies/Screenshots/Downloads), red unplayed count badge,
 * and multi-select checkmark circle.
 */
@Composable
fun MxFolderGlyph(
    folderName: String,
    isAudio: Boolean,
    newCount: Int,
    selected: Boolean,
    selectionMode: Boolean,
    scale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    val w: Dp = (58f * scale).dp
    val h: Dp = (44f * scale).dp

    Box(modifier = modifier.size(w, h)) {
        // Flat MX folder silhouette drawn directly on Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val fw = size.width
            val fh = size.height
            val r = 4.5f * density
            val tabH = fh * 0.22f
            val path = Path().apply {
                moveTo(0f, r)
                quadraticTo(0f, 0f, r, 0f)
                lineTo(fw * 0.40f, 0f)
                lineTo(fw * 0.50f, tabH)
                lineTo(fw - r, tabH)
                quadraticTo(fw, tabH, fw, tabH + r)
                lineTo(fw, fh - r)
                quadraticTo(fw, fh, fw - r, fh)
                lineTo(r, fh)
                quadraticTo(0f, fh, 0f, fh - r)
                close()
            }
            drawPath(path = path, color = if (selected) palette.folderTileDark else Color(0xFF5D6570))
        }

        // Center inner icon or multi-select checkmark
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = (h * 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size((22f * scale).dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MxIcons.Check,
                        contentDescription = "Selected",
                        tint = Color(0xFF20242A),
                        modifier = Modifier.size((15f * scale).dp),
                    )
                }
            } else if (!selectionMode) {
                val glyph = MxIcons.forFolderName(folderName, isAudio)
                if (glyph != MxIcons.Folder) {
                    Icon(
                        imageVector = glyph,
                        contentDescription = null,
                        tint = Color(0xCC1E2228),
                        modifier = Modifier.size((20f * scale).dp),
                    )
                }
            }
        }

        // Top-right MX red unplayed count badge
        if (newCount > 0 && !selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(4.dp.roundToPx(), (-4).dp.roundToPx()) }
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(palette.badgeRed),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (newCount > 99) "99+" else newCount.toString(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}
