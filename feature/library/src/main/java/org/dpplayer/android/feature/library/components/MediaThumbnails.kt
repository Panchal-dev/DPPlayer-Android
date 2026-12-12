package org.dpplayer.android.feature.library.components

import org.dpplayer.android.core.designsystem.DpBrandMark
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dpplayer.android.core.data.thumbs.ThumbnailEngine
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.model.MediaFormatters
import org.koin.compose.koinInject

/**
 * Reusable black-frame-skipping Video / Audio thumbnail box backed by ThumbnailEngine (Memory + Disk LRU).
 * Renders neutral dark slate placeholder (#3A4350) with subtle play glyph while loading or on unreadable codecs.
 */
@Composable
fun MediaThumbnailBox(
    uri: String,
    isAudio: Boolean,
    durationMs: Long,
    progressFraction: Float,
    showThumbnails: Boolean,
    framePositionMs: Long = 0L,
    cornerRadius: Dp = 8.dp,
    verboseDuration: Boolean = false,
    selected: Boolean = false,
    isNew: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMxPalette.current
    val thumbEngine: ThumbnailEngine = koinInject()
    val bucket = if (isAudio) 0L else thumbEngine.positionBucket(framePositionMs)
    var bitmap by remember(uri, isAudio, showThumbnails) {
        mutableStateOf(
            if (!showThumbnails) null
            else if (isAudio) thumbEngine.peekAudioMemory(uri, maxPx = 280)
            else thumbEngine.peekVideoMemory(uri, positionMs = framePositionMs) ?: thumbEngine.lastVideoFrame(uri)
        )
    }

    LaunchedEffect(uri, bucket, isAudio, showThumbnails) {
        if (!showThumbnails) {
            bitmap = null
            return@LaunchedEffect
        }
        if (isAudio) {
            if (bitmap == null) bitmap = thumbEngine.loadAudioArt(uri, maxPx = 280)
        } else {
            // A position change should not blank a perfectly good image for the same URI.
            val exact = thumbEngine.peekVideoMemory(uri, framePositionMs)
            if (exact != null) {
                bitmap = exact
                return@LaunchedEffect
            }
            if (bitmap == null && bucket != 0L) bitmap = thumbEngine.cachedPoster(uri)
            thumbEngine.loadVideoThumbnail(uri, positionMs = framePositionMs, widthPx = 320, heightPx = 180)
                ?.let { bitmap = it }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(palette.folderTileDark),
    ) {
        val imageBmp = remember(bitmap) { bitmap?.asImageBitmap() }
        if (imageBmp != null) {
            Image(
                bitmap = imageBmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!isAudio) {
            DpBrandMark(Modifier.align(Alignment.Center).size(28.dp))
        } else {
            Icon(
                imageVector = MxIcons.MusicNote,
                contentDescription = null,
                tint = Color(0x88FFFFFF),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(28.dp),
            )
        }

        // Duration pill bottom-right
        if (durationMs > 0L) {
            val durLabel = if (verboseDuration) {
                MediaFormatters.formatVerboseDuration(durationMs)
            } else {
                MediaFormatters.formatTime(durationMs)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 5.dp, bottom = if (progressFraction > 0f) 7.dp else 5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = durLabel,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }

        // Blue watched progress bar along bottom edge
        if (progressFraction > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color(0x55FFFFFF)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(palette.accent),
                )
            }
        }

        // Crisp red NEW pill on top-right of video frame for unplayed new videos
        if (isNew && !selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.badgeRed)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "NEW",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
        }

        // Selection checkmark overlay (MX multi-select)
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x55000000)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MxIcons.Check,
                    contentDescription = "Selected",
                    tint = Color(0xFF1A1E24),
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

/** Green "SRT" companion subtitle badge seen in MX Player video rows. */
@Composable
fun SrtBadge(modifier: Modifier = Modifier) {
    val palette = LocalMxPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(palette.srtGreen)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = "SRT",
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
