@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.feature.player.components

import android.graphics.Color
import org.dpplayer.android.core.model.SubtitleFontFamily
import android.util.TypedValue
import android.graphics.Typeface
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.VideoColorFilter
import org.dpplayer.android.core.model.ZoomMode
import org.dpplayer.android.feature.player.R
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Hybrid Native Video Surface Host:
 *  - Default: Zero-copy hardware SurfaceView (lowest battery, 4K/10-bit HDR smoothness, Compose sync fix enabled)
 *  - On-demand: Automatically swaps to TextureView whenever Mirror, Vertical Flip, Smart Enhance, or Display
 *    color filters (Contrast/Saturation/Hue/Gamma) are active!
 *  - Applies exact MX Zoom modes (FIT / STRETCH / CROP / 100% / CUSTOM pinch) and live SubtitleView styling.
 */
@Composable
fun HybridVideoSurface(
    player: ExoPlayer?,
    useTextureView: Boolean,
    zoomMode: ZoomMode,
    customScale: Float,
    panX: Float = 0f,
    panY: Float = 0f,
    mirror: Boolean,
    verticalFlip: Boolean,
    colorFilter: VideoColorFilter,
    settings: AppSettings,
    inPip: Boolean,
    onFrameMeasured: (Float, Float, Float, Float) -> Unit,
    onSurfaceViewReady: (View?) -> Unit,
    onVideoBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reapply = remember(useTextureView) { arrayOfNulls<() -> Unit>(1) }
    val activeViewHolder = remember(useTextureView) { arrayOfNulls<PlayerView>(1) }
    val lastTransformKey = remember(useTextureView) { arrayOfNulls<Any>(1) }
    val lastSubtitleKey = remember(useTextureView) { arrayOfNulls<Any>(1) }
    val lastReportedBounds = remember(useTextureView) { arrayOfNulls<Rect>(1) }

    DisposableEffect(useTextureView) {
        onDispose {
            activeViewHolder[0]?.player = null
            activeViewHolder[0] = null
            onSurfaceViewReady(null)
        }
    }

    key(useTextureView) {
        AndroidView(
            modifier = modifier.fillMaxSize(),
            factory = { ctx ->
                val layoutRes = if (useTextureView) R.layout.view_player_texture else R.layout.view_player_surface
                (LayoutInflater.from(ctx).inflate(layoutRes, null, false) as PlayerView).apply {
                    useController = false
                    keepScreenOn = false
                    setKeepContentOnPlayerReset(true)
                    if (!useTextureView) {
                        runCatching {
                            PlayerView::class.java
                                .getMethod("setEnableComposeSurfaceSyncWorkaround", Boolean::class.javaPrimitiveType)
                                .invoke(this, true)
                        }
                    }
                    val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                        reapply[0]?.invoke()
                    }
                    addOnLayoutChangeListener(listener)
                    findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)?.addOnLayoutChangeListener(listener)
                    activeViewHolder[0] = this
                }
            },
            update = { pv ->
                if (pv.player !== player) {
                    pv.player = player
                }
                val vs = player?.videoSize
                val tKey = listOf(player, zoomMode, customScale, panX, panY, mirror, verticalFlip, colorFilter, inPip, vs?.width, vs?.height, vs?.pixelWidthHeightRatio)
                if (lastTransformKey[0] != tKey) {
                    lastTransformKey[0] = tKey
                    onSurfaceViewReady(pv.videoSurfaceView)
                    reapply[0] = {
                        val frame = pv.findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)
                        if (!inPip && frame != null && frame.width > 0 && frame.height > 0) {
                            onFrameMeasured(frame.width.toFloat(), frame.height.toFloat(), pv.width.toFloat(), pv.height.toFloat())
                        }
                        applyZoomAndTransforms(
                            pv = pv,
                            player = player,
                            zoomMode = zoomMode,
                            customScale = customScale,
                            panX = panX,
                            panY = panY,
                            mirror = mirror,
                            verticalFlip = verticalFlip,
                            colorFilter = colorFilter,
                            inPip = inPip,
                            onVideoBoundsChanged = { rect ->
                                if (lastReportedBounds[0] != rect) {
                                    lastReportedBounds[0] = Rect(rect)
                                    onVideoBoundsChanged(rect)
                                }
                            },
                        )
                    }
                    reapply[0]?.invoke()
                }
                val sKey = listOf(
                    settings.subtitleTextSizeSp, settings.subtitleSizePreset, settings.subtitleCustomFraction,
                    settings.subtitleTextColorHex, settings.subtitleBackgroundBox, settings.subtitleBackgroundColorHex,
                    settings.subtitleOutlineEnabled, settings.subtitleShadow, settings.subtitleImproveStroke,
                    settings.subtitleFontFamily, settings.subtitleBold, settings.subtitleBottomMarginPct,
                    settings.subtitleFitToVideo, settings.subtitleIgnoreSsaFont, settings.subtitlePanelEnabled,
                    settings.subtitleImproveSsa,
                )
                if (lastSubtitleKey[0] != sKey) {
                    lastSubtitleKey[0] = sKey
                    applySubtitleStyling(pv, settings)
                }
            },
        )
    }
}

private fun applyZoomAndTransforms(
    pv: PlayerView,
    player: ExoPlayer?,
    zoomMode: ZoomMode,
    customScale: Float,
    panX: Float,
    panY: Float,
    mirror: Boolean,
    verticalFlip: Boolean,
    colorFilter: VideoColorFilter,
    inPip: Boolean,
    onVideoBoundsChanged: (Rect) -> Unit,
) {
    val frame = pv.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame) ?: return
    if (inPip) {
        frame.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        frame.scaleX = 1f
        frame.scaleY = 1f
        frame.translationX = 0f
        frame.translationY = 0f
        return
    }

    val surface = pv.videoSurfaceView
    val needsMatrixTransform = mirror || verticalFlip || zoomMode == ZoomMode.ORIGINAL_100 || zoomMode == ZoomMode.CUSTOM

    if (!needsMatrixTransform) {
        frame.scaleX = 1f
        frame.scaleY = 1f
        frame.translationX = 0f
        frame.translationY = 0f
        frame.resizeMode = when (zoomMode) {
            ZoomMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            ZoomMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            ZoomMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    } else {
        frame.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        val fw = frame.width.toFloat()
        val fh = frame.height.toFloat()
        val cw = pv.width.toFloat()
        val ch = pv.height.toFloat()
        var sx = 1f
        var sy = 1f
        if (fw > 0f && fh > 0f) {
            when (zoomMode) {
                ZoomMode.STRETCH -> {
                    sx = cw / fw
                    sy = ch / fh
                }
                ZoomMode.CROP -> {
                    val s = max(cw / fw, ch / fh)
                    sx = s
                    sy = s
                }
                ZoomMode.ORIGINAL_100 -> {
                    val vs = player?.videoSize
                    if (vs != null && vs.width > 0) {
                        val s = (vs.width * vs.pixelWidthHeightRatio) / fw
                        sx = s
                        sy = s
                    }
                }
                ZoomMode.CUSTOM -> {
                    sx = customScale
                    sy = customScale
                }
                ZoomMode.FIT -> Unit
            }
        }
        // Android's default pivot follows the centre through resizes and rotation.
        frame.scaleX = if (mirror) -sx else sx
        frame.scaleY = if (verticalFlip) -sy else sy
        if (zoomMode == ZoomMode.CUSTOM && sx > 1.01f && fw > 0f && fh > 0f) {
            val maxTx = ((sx * fw - cw) / 2f).coerceAtLeast(0f)
            val maxTy = ((sy * fh - ch) / 2f).coerceAtLeast(0f)
            frame.translationX = (panX * cw).coerceIn(-maxTx, maxTx)
            frame.translationY = (panY * ch).coerceIn(-maxTy, maxTy)
        } else {
            frame.translationX = 0f
            frame.translationY = 0f
        }
    }

    // Apply Smart Enhance & Display Color Filter on TextureView
    if (surface is TextureView) {
        val enh = colorFilter.smartEnhance
        val sat = colorFilter.saturation * (if (enh) 1.12f else 1f)
        val con = colorFilter.contrast * colorFilter.gamma * (if (enh) 1.10f else 1f)
        val hue = colorFilter.hue
        if (sat == 1f && con == 1f && hue == 0f) {
            surface.setLayerType(View.LAYER_TYPE_NONE, null)
        } else {
            val cm = ColorMatrix().apply { setSaturation(sat) }
            if (hue != 0f) {
                val r = Math.toRadians(hue.toDouble())
                val cs = cos(r).toFloat()
                val sn = sin(r).toFloat()
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            0.213f + cs * 0.787f - sn * 0.213f, 0.715f - cs * 0.715f - sn * 0.715f, 0.072f - cs * 0.072f + sn * 0.928f, 0f, 0f,
                            0.213f - cs * 0.213f + sn * 0.143f, 0.715f + cs * 0.285f + sn * 0.140f, 0.072f - cs * 0.072f - sn * 0.283f, 0f, 0f,
                            0.213f - cs * 0.213f - sn * 0.787f, 0.715f - cs * 0.715f + sn * 0.715f, 0.072f + cs * 0.928f + sn * 0.072f, 0f, 0f,
                            0f, 0f, 0f, 1f, 0f,
                        )
                    )
                )
            }
            val t = (-0.5f * con + 0.5f) * 255f
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        con, 0f, 0f, 0f, t,
                        0f, con, 0f, 0f, t,
                        0f, 0f, con, 0f, t,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
            )
            surface.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { this.colorFilter = ColorMatrixColorFilter(cm) })
        }
    }

    // Report visible video bounds for smooth PiP sourceRectHint animation
    val rect = Rect()
    if (frame.getGlobalVisibleRect(rect) && !rect.isEmpty) {
        onVideoBoundsChanged(rect)
    }
}

private fun applySubtitleStyling(pv: PlayerView, settings: AppSettings) {
    val sv = pv.subtitleView ?: return

    // Exact MX text size (10..60 sp live slider)
    sv.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, settings.subtitleTextSizeSp.coerceIn(10, 60).toFloat())

    // Bottom margin (0..40 -> 0%..40% bottom padding fraction)
    sv.setBottomPaddingFraction((settings.subtitleBottomMarginPct.coerceIn(0, 40)) / 100f)

    // Embedded SSA/ASS style & font controls
    sv.setApplyEmbeddedStyles(settings.subtitleImproveSsa)
    sv.setApplyEmbeddedFontSizes(!settings.subtitleIgnoreSsaFont)

    // Text color, Background box color, Panel backdrop window color
    val fg = runCatching { Color.parseColor(settings.subtitleTextColorHex) }.getOrDefault(Color.WHITE)
    val bg = if (settings.subtitleBackgroundBox) {
        runCatching { Color.parseColor(settings.subtitleBackgroundColorHex) }.getOrDefault(0x99000000.toInt())
    } else {
        Color.TRANSPARENT
    }
    val windowCol = if (settings.subtitlePanelEnabled) 0x78000000 else Color.TRANSPARENT

    // Edge / Stroke / Shadow rendering
    val edgeType = when {
        settings.subtitleOutlineEnabled || settings.subtitleImproveStroke -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
        settings.subtitleShadow -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        else -> CaptionStyleCompat.EDGE_TYPE_NONE
    }

    // Font family + Bold
    val baseTypeface = when (settings.subtitleFontFamily) {
        SubtitleFontFamily.DEFAULT -> Typeface.DEFAULT
        SubtitleFontFamily.SANS_SERIF -> Typeface.SANS_SERIF
        SubtitleFontFamily.SERIF -> Typeface.SERIF
        SubtitleFontFamily.MONOSPACE -> Typeface.MONOSPACE
        SubtitleFontFamily.BOLD_SANS -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val finalTypeface = if (settings.subtitleBold && settings.subtitleFontFamily != SubtitleFontFamily.BOLD_SANS) {
        Typeface.create(baseTypeface, Typeface.BOLD)
    } else {
        baseTypeface
    }

    sv.setStyle(
        CaptionStyleCompat(
            fg,
            bg,
            windowCol,
            edgeType,
            Color.BLACK,
            finalTypeface,
        )
    )
}
