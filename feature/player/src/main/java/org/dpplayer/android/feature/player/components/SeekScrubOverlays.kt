package org.dpplayer.android.feature.player.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.SeekPreviewSize
import org.dpplayer.android.feature.player.ScrubPreviewState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating seekbar thumbnail preview card (clamped safely inside screen horizontal edges).
 * Shows extracted video frame + timestamp on local files, or clean timestamp pill on streams.
 */
@Composable
fun FloatingSeekPreviewCard(
    scrub: ScrubPreviewState,
    previewSize: SeekPreviewSize,
    enabled: Boolean,
    containerWidthPx: Int,
    modifier: Modifier = Modifier,
) {
    val localDensity = LocalDensity.current
    val visible = enabled && scrub.active && !scrub.filmstripExpanded
    val cardWidthDp = if (scrub.hasFrames) previewSize.widthDp.dp else 88.dp
    val imgHeightDp = (previewSize.widthDp * 9f / 16f).dp
    val cardWidthPx = with(localDensity) { cardWidthDp.toPx() }
    val marginPx = with(localDensity) { 10.dp.toPx() }
    val maxOffsetX = (containerWidthPx - cardWidthPx - marginPx).coerceAtLeast(marginPx)
    val clampedX = (scrub.thumbX - cardWidthPx / 2f).coerceIn(marginPx, maxOffsetX)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.offset { IntOffset(clampedX.roundToInt(), 0) },
    ) {
        Column(
            modifier = Modifier
                .width(cardWidthDp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xE6141414))
                .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(8.dp))
                .padding(3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (scrub.hasFrames) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(imgHeightDp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF262B33)),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = scrub.previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            Text(
                text = MediaFormatters.formatTime(scrub.positionMs),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 3.dp),
            )
        }
    }
}

/**
 * Pure YouTube-style Swipe-Up / Swipe-Down Filmstrip Timeline Overlay:
 *  - ZERO clutter: no "Seek" button, no "X" close button, no hint text!
 *  - Clean white timestamp centered above the thin progress line & contiguous frame strip
 *  - Fixed crisp white vertical playhead bar down the center
 *  - Scroll horizontally to scrub; tap any frame to jump; SWIPE DOWN anywhere (or tap above) to close!
 */
@Composable
fun SwipeUpFilmstripOverlay(
    scrub: ScrubPreviewState,
    durationMs: Long,
    onPositionPreview: (Long) -> Unit,
    onConfirmSeek: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val localDensity = LocalDensity.current
    val swipeDownThresholdPx = with(localDensity) { 34.dp.toPx() }
    val listState = rememberLazyListState()
    val latestScrubPosMs by rememberUpdatedState(scrub.positionMs)

    LaunchedEffect(scrub.filmstripExpanded, scrub.filmstripFrames.size) {
        if (scrub.filmstripExpanded && scrub.filmstripFrames.isNotEmpty()) {
            val targetIdx = scrub.filmstripFrames.indices.minByOrNull { idx ->
                abs(scrub.filmstripFrames[idx].timestampMs - scrub.positionMs)
            } ?: 0
            listState.scrollToItem(targetIdx)
        }
    }

    LaunchedEffect(scrub.filmstripExpanded, scrub.filmstripFrames) {
        if (!scrub.filmstripExpanded || scrub.filmstripFrames.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.minByOrNull { item ->
                abs((item.offset + item.size / 2) - center)
            }?.index
        }
            .distinctUntilChanged()
            .collect { centerIdx ->
                if (centerIdx != null && centerIdx in scrub.filmstripFrames.indices) {
                    onPositionPreview(scrub.filmstripFrames[centerIdx].timestampMs)
                }
            }
    }

    AnimatedVisibility(
        visible = scrub.filmstripExpanded,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Swipe DOWN anywhere closes the filmstrip smoothly (mirror of swipe UP to open)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var closedBySwipe = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            val dx = ch.position.x - startPos.x
                            val dy = ch.position.y - startPos.y
                            if (!closedBySwipe && dy >= swipeDownThresholdPx && dy > abs(dx) * 1.15f) {
                                closedBySwipe = true
                                ch.consume()
                                onConfirmSeek(latestScrubPosMs)
                                break
                            }
                        }
                    }
                },
        ) {
            // Transparent tap zone above filmstrip: tapping video commits seek & closes cleanly
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = { onConfirmSeek(scrub.positionMs) },
                    ),
            )

            // Pure YouTube bottom filmstrip dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.28f to Color(0xBB000000),
                            1.0f to Color(0xEA000000),
                        )
                    )
                    .navigationBarsPadding()
                    .padding(top = 14.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Clean centered timestamp (identical to YouTube 10:17 / 9:47)
                Text(
                    text = MediaFormatters.formatTime(scrub.positionMs),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )

                Spacer(Modifier.height(10.dp))

                // Thin full-width progress bar directly above the frame tiles
                val frac = if (durationMs > 0L) (scrub.positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x55FFFFFF)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .fillMaxHeight()
                            .background(Color.White),
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Contiguous YouTube-style frame strip + fixed white center playhead bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (scrub.filmstripFrames.isEmpty()) {
                        Text(
                            text = MediaFormatters.formatTime(scrub.positionMs),
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                        )
                    } else {
                        val sidePad = (screenWidthDp / 2) - 58.dp
                        LazyRow(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = sidePad.coerceAtLeast(16.dp)),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(scrub.filmstripFrames, key = { idx, f -> "${idx}_${f.timestampMs}" }) { _, frame ->
                                Box(
                                    modifier = Modifier
                                        .width(116.dp)
                                        .height(64.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF1E222A))
                                        .clickable { onConfirmSeek(frame.timestampMs) },
                                ) {
                                    val bmp = frame.bitmap
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Crisp fixed white vertical center playhead bar
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(74.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                    )
                }
            }
        }
    }
}
