package org.dpplayer.android.feature.player.controllers

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

/**
 * Syncs Android status bar & navigation buttons 1:1 with the player controls visibility.
 * Never reveals bars during Lock Mode, PiP, Long-Press Speed, or open side panels.
 */
object SystemBarsController {

    fun setupEdgeToEdge(window: Window) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val ctrl = WindowInsetsControllerCompat(window, window.decorView)
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl.isAppearanceLightStatusBars = false
        ctrl.isAppearanceLightNavigationBars = false
    }

    fun setSystemBarsVisible(window: Window, visible: Boolean) {
        val ctrl = WindowInsetsControllerCompat(window, window.decorView)
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) {
            ctrl.show(WindowInsetsCompat.Type.systemBars())
        } else {
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/**
 * Pure YouTube-style Native Picture-in-Picture helper (NO Draw-Over-Other-Apps permission needed).
 *  - API 31+ (Android 12/13/14/15/16): setAutoEnterEnabled(pipEligible && isPlaying) + seamless resize
 *  - API 26-30: manual enterPictureInPictureMode in Activity.onUserLeaveHint()
 *  - Clamps aspect ratio cleanly into Android's mandatory [0.418, 2.39] range
 */
object PipController {
    const val ACTION_PIP_CONTROL = "org.dpplayer.android.ACTION_PIP_CONTROL"
    const val EXTRA_OP = "pip_op"
    const val OP_PREV = 1
    const val OP_PLAY_PAUSE = 2
    const val OP_NEXT = 3

    fun isSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 26 &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun clampAspectRatio(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 16 to 9
        val ratio = width.toFloat() / height.toFloat()
        return when {
            ratio > 2.39f -> 239 to 100
            ratio < 0.418f -> 418 to 1000
            else -> width to height
        }
    }

    fun buildParams(
        context: Context,
        videoWidth: Int,
        videoHeight: Int,
        isPlaying: Boolean,
        autoEnterEligible: Boolean,
        showControls: Boolean,
        sourceRectHint: Rect?,
    ): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < 26) return null
        val (rw, rh) = clampAspectRatio(videoWidth, videoHeight)
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(rw, rh))

        if (showControls) {
            builder.setActions(
                listOf(
                    remoteAction(context, android.R.drawable.ic_media_previous, "Previous", OP_PREV),
                    remoteAction(
                        context,
                        if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                        if (isPlaying) "Pause" else "Play",
                        OP_PLAY_PAUSE,
                    ),
                    remoteAction(context, android.R.drawable.ic_media_next, "Next", OP_NEXT),
                )
            )
        } else {
            builder.setActions(emptyList())
        }

        if (sourceRectHint != null && !sourceRectHint.isEmpty) {
            builder.setSourceRectHint(sourceRectHint)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setAutoEnterEnabled(autoEnterEligible && isPlaying)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    fun updateParams(
        activity: Activity,
        videoWidth: Int,
        videoHeight: Int,
        isPlaying: Boolean,
        autoEnterEligible: Boolean,
        showControls: Boolean,
        sourceRectHint: Rect?,
    ) {
        if (Build.VERSION.SDK_INT < 26 || !isSupported(activity)) return
        runCatching {
            buildParams(
                activity,
                videoWidth,
                videoHeight,
                isPlaying,
                autoEnterEligible,
                showControls,
                sourceRectHint,
            )?.let { activity.setPictureInPictureParams(it) }
        }
    }

    fun enterPip(
        activity: Activity,
        videoWidth: Int,
        videoHeight: Int,
        isPlaying: Boolean,
        showControls: Boolean,
        sourceRectHint: Rect?,
    ): Boolean {
        if (Build.VERSION.SDK_INT < 26 || !isSupported(activity)) return false
        return runCatching {
            val params = buildParams(
                activity,
                videoWidth,
                videoHeight,
                isPlaying,
                autoEnterEligible = true,
                showControls = showControls,
                sourceRectHint = sourceRectHint,
            ) ?: return false
            activity.enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }

    private fun remoteAction(context: Context, iconRes: Int, title: String, op: Int): RemoteAction {
        val intent = Intent(ACTION_PIP_CONTROL)
            .setPackage(context.packageName)
            .putExtra(EXTRA_OP, op)
        val pi = PendingIntent.getBroadcast(
            context,
            op,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return RemoteAction(Icon.createWithResource(context, iconRes), title, title, pi)
    }
}

/**
 * Captures a crisp video frame from EITHER SurfaceView (PixelCopy API 26+) OR TextureView (getBitmap)
 * and saves it to Pictures/Screenshots via MediaStore.
 */
object VideoScreenshotSaver {

    suspend fun captureAndSave(
        context: Context,
        surfaceView: View?,
        videoWidth: Int,
        videoHeight: Int,
    ): Boolean {
        val bmp = captureBitmap(surfaceView, videoWidth, videoHeight) ?: return false
        return withContext(Dispatchers.IO) {
            val name = "DP_${System.currentTimeMillis()}.jpg"
            val ok = saveJpeg(context, bmp, name)
            bmp.recycle()
            ok
        }
    }

    private suspend fun captureBitmap(view: View?, vw: Int, vh: Int): Bitmap? {
        if (view == null) return null
        if (view is TextureView) {
            return runCatching {
                if (vw > 0 && vh > 0) view.getBitmap(vw, vh) else view.bitmap
            }.getOrNull()
        }
        if (view is SurfaceView && Build.VERSION.SDK_INT >= 26) {
            val w = if (vw > 0) vw else view.width.coerceAtLeast(1)
            val h = if (vh > 0) vh else view.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            return suspendCancellableCoroutine { cont ->
                try {
                    PixelCopy.request(
                        view,
                        bmp,
                        { copyResult ->
                            if (cont.isActive) {
                                if (copyResult == PixelCopy.SUCCESS) cont.resume(bmp)
                                else {
                                    bmp.recycle()
                                    cont.resume(null)
                                }
                            }
                        },
                        Handler(Looper.getMainLooper()),
                    )
                } catch (_: Throwable) {
                    bmp.recycle()
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
        return null
    }

    private fun saveJpeg(context: Context, bmp: Bitmap, fileName: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Screenshots")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return@runCatching false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            true
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Screenshots").apply { mkdirs() }
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 95, out) }
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf("image/jpeg"), null)
            true
        }
    }.getOrDefault(false)
}
