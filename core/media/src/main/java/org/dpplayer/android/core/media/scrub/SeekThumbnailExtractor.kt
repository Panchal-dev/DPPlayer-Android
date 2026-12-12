package org.dpplayer.android.core.media.scrub

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.LruCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

data class FilmstripFrame(
    val timestampMs: Long,
    val bitmap: Bitmap?,
)

/**
 * Dual-mode background frame extractor powering:
 *  1. Floating Seekbar Thumbnail Preview (40ms debounced, clamped card above thumb)
 *  2. YouTube-style Swipe-Up Filmstrip Timeline (horizontal strip of frames around current timestamp)
 *
 * Uses a single dedicated low-priority HandlerThread and a 12 MB Bitmap LRU cache.
 * Automatically falls back to timestamp-only mode on network streams or unsupported codecs.
 */
class SeekThumbnailExtractor(private val context: Context) {

    private val cache = object : LruCache<Int, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null

    @Volatile
    private var retriever: MediaMetadataRetriever? = null

    @Volatile
    private var generation: Int = 0

    @Volatile
    private var framesSupported: Boolean = false

    @Volatile
    private var pendingBucket: Int = -1

    private var durationMs: Long = 0L
    private var intervalMs: Long = 3_000L
    private var thumbWidthPx: Int = 240
    private var thumbHeightPx: Int = 135
    private var currentKey: String? = null
    private var prefetchIndex: Int = 1
    private var prefetchMaxBucket: Int = 0
    private var prefetchEnabled: Boolean = true
    private var isScrubbing: Boolean = false

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _hasVideoFrames = MutableStateFlow(false)
    val hasVideoFrames: StateFlow<Boolean> = _hasVideoFrames.asStateFlow()

    private val _filmstripFrames = MutableStateFlow<List<FilmstripFrame>>(emptyList())
    val filmstripFrames: StateFlow<List<FilmstripFrame>> = _filmstripFrames.asStateFlow()

    fun open(
        uriString: String?,
        videoDurationMs: Long,
        widthPx: Int = 240,
        enablePrefetch: Boolean = true,
    ) {
        val key = "$uriString|$videoDurationMs|$widthPx|$enablePrefetch"
        if (key == currentKey) return
        release()
        currentKey = key
        durationMs = videoDurationMs
        prefetchEnabled = enablePrefetch
        thumbWidthPx = widthPx.coerceIn(120, 320)
        thumbHeightPx = (thumbWidthPx * 9 / 16).coerceAtLeast(68)

        if (uriString.isNullOrBlank() || videoDurationMs <= 0L) return
        val uri = Uri.parse(uriString)
        val scheme = uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https" || scheme == "rtsp") {
            framesSupported = false
            _hasVideoFrames.value = false
            return
        }

        intervalMs = (videoDurationMs / 100L).coerceIn(2_000L, 45_000L)
        prefetchMaxBucket = (videoDurationMs / intervalMs).toInt().coerceAtMost(100)
        val gen = ++generation

        val thread = HandlerThread("dp-seek-preview", Process.THREAD_PRIORITY_BACKGROUND).also { it.start() }
        val handler = Handler(thread.looper)
        workerThread = thread
        workerHandler = handler

        handler.post {
            try {
                val r = MediaMetadataRetriever()
                r.setDataSource(context, uri)
                if (gen != generation) {
                    r.release()
                    return@post
                }
                retriever = r
                val probe = decodeBucket(0)
                framesSupported = probe != null
                _hasVideoFrames.value = framesSupported
                if (probe != null) {
                    cache.put(0, probe)
                    _previewBitmap.value = probe
                }
                if (framesSupported && prefetchEnabled) {
                    prefetchIndex = 1
                    handler.postDelayed(prefetchTask, 2_500L)
                }
            } catch (_: Throwable) {
                framesSupported = false
                _hasVideoFrames.value = false
            }
        }
    }

    fun beginScrub() {
        isScrubbing = true
        workerHandler?.removeCallbacks(prefetchTask)
    }

    fun requestFrameAt(positionMs: Long) {
        if (!framesSupported || durationMs <= 0L) return
        val bucket = (positionMs.coerceIn(0L, durationMs) / intervalMs).toInt()
        val cached = cache.get(bucket)
        if (cached != null) {
            _previewBitmap.value = cached
            pendingBucket = -1
            return
        }
        pendingBucket = bucket
        workerHandler?.removeCallbacks(fetchSingleTask)
        workerHandler?.postDelayed(fetchSingleTask, 35L)
    }

    /**
     * Populates a contiguous filmstrip (up to [frameCount] frames) spanning the video or centered around
     * [centerMs] for the YouTube-style swipe-up timeline scrubber.
     */
    fun loadFilmstrip(centerMs: Long, frameCount: Int = 18) {
        if (!framesSupported || durationMs <= 0L) {
            _filmstripFrames.value = emptyList()
            return
        }
        val count = frameCount.coerceIn(8, 28)
        val spanMs = min(durationMs, max(90_000L, durationMs / 2L))
        val halfSpan = spanMs / 2L
        val startMs = (centerMs - halfSpan).coerceIn(0L, (durationMs - spanMs).coerceAtLeast(0L))
        val stepMs = (spanMs / (count - 1).coerceAtLeast(1)).coerceAtLeast(1_000L)

        val initialSlots = (0 until count).map { i ->
            val ts = (startMs + i * stepMs).coerceIn(0L, durationMs)
            val b = (ts / intervalMs).toInt()
            FilmstripFrame(timestampMs = ts, bitmap = cache.get(b))
        }
        _filmstripFrames.value = initialSlots

        val gen = generation
        workerHandler?.post {
            val updated = initialSlots.toMutableList()
            for (i in updated.indices) {
                if (gen != generation) return@post
                if (updated[i].bitmap != null) continue
                val ts = updated[i].timestampMs
                val b = (ts / intervalMs).toInt()
                val bmp = cache.get(b) ?: decodeAtTimeMs(ts)?.also { cache.put(b, it) }
                if (bmp != null) {
                    updated[i] = updated[i].copy(bitmap = bmp)
                    _filmstripFrames.value = updated.toList()
                }
            }
        }
    }

    fun endScrub() {
        isScrubbing = false
        pendingBucket = -1
        workerHandler?.removeCallbacks(fetchSingleTask)
        _filmstripFrames.value = emptyList()
        if (framesSupported && prefetchEnabled && retriever != null) {
            workerHandler?.postDelayed(prefetchTask, 2_500L)
        }
    }

    fun trimMemory() {
        cache.evictAll()
        _previewBitmap.value = null
        _filmstripFrames.value = emptyList()
    }

    private val fetchSingleTask = Runnable {
        val b = pendingBucket
        if (b < 0 || retriever == null) return@Runnable
        val bmp = cache.get(b) ?: decodeBucket(b)?.also { cache.put(b, it) }
        if (b == pendingBucket && bmp != null) {
            _previewBitmap.value = bmp
        }
        if (b == pendingBucket) pendingBucket = -1
    }

    private val prefetchTask: Runnable = object : Runnable {
        override fun run() {
            if (retriever == null) return
            if (isScrubbing || pendingBucket >= 0) {
                workerHandler?.postDelayed(this, 450L)
                return
            }
            while (prefetchIndex <= prefetchMaxBucket && cache.get(prefetchIndex) != null) {
                prefetchIndex++
            }
            if (prefetchIndex > prefetchMaxBucket) return
            val b = prefetchIndex++
            decodeBucket(b)?.let { cache.put(b, it) }
            workerHandler?.postDelayed(this, 130L)
        }
    }

    private fun decodeBucket(bucket: Int): Bitmap? {
        val tMs = min(bucket * intervalMs, max(0L, durationMs - 300L))
        return decodeAtTimeMs(tMs)
    }

    private fun decodeAtTimeMs(tMs: Long): Bitmap? {
        val r = retriever ?: return null
        val tUs = tMs.coerceAtLeast(0L) * 1000L
        return try {
            val rawBmp = if (Build.VERSION.SDK_INT >= 27) {
                r.getScaledFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, thumbWidthPx, thumbHeightPx)
            } else {
                r.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { raw ->
                    val scaledH = (raw.height * thumbWidthPx.toFloat() / raw.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                    val out = Bitmap.createScaledBitmap(raw, thumbWidthPx, scaledH, true)
                    if (out !== raw) raw.recycle()
                    out
                }
            }
            if (rawBmp != null && rawBmp.config != Bitmap.Config.RGB_565) {
                val rgb = runCatching { rawBmp.copy(Bitmap.Config.RGB_565, false) }.getOrNull()
                if (rgb != null) { rawBmp.recycle(); rgb } else rawBmp
            } else {
                rawBmp
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun release() {
        generation++
        currentKey = null
        isScrubbing = false
        pendingBucket = -1
        framesSupported = false
        _hasVideoFrames.value = false
        _previewBitmap.value = null
        _filmstripFrames.value = emptyList()

        val t = workerThread
        val r = retriever
        workerThread = null
        workerHandler = null
        retriever = null
        cache.evictAll()

        if (t != null) {
            Handler(t.looper).post {
                runCatching { r?.release() }
                t.quitSafely()
            }
        } else {
            runCatching { r?.release() }
        }
    }
}
