package org.dpplayer.android.core.data.thumbs

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/**
 * Single high-performance Thumbnail & Frame Pipeline for DP Player v3.0 (zero Coil bloat):
 *  - Tier 1: Bounded in-memory Bitmap LruCache
 *  - Tier 2: Persistent Disk JPEG cache (cacheDir/dp_thumbs_v3, auto-trimmed to 64 MB)
 *  - Resume-position frame bucketing (5s buckets) so Local History shows exact watch progress frame
 *  - Mean-luminance black-frame skip (tries resume pos, +/-3s, -8s, 10%, 25%, 50%, 75%, MediaStore)
 *  - Embedded audio album art decoder
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThumbnailEngine(private val context: Context) {

    private val decodeDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(2)
    private val maxCacheBytes: Int = (Runtime.getRuntime().maxMemory() / 20L)
        .coerceIn(4L * 1024L * 1024L, 10L * 1024L * 1024L).toInt()
    private val memoryCache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    // Keep only keys here. The bitmap LRU remains the sole owner of decoded pixels.
    private val lastVideoKey = LruCache<String, String>(512)
    private val diskWriteCounter = AtomicInteger(0)
    private val diskDir: File by lazy {
        File(context.cacheDir, "dp_thumbs_v3").apply { mkdirs() }
    }

    fun positionBucket(positionMs: Long): Long = positionMs.coerceAtLeast(0L) / POSITION_BUCKET_MS

    fun peekVideoMemory(uriString: String, positionMs: Long = 0L, widthPx: Int = 320): Bitmap? {
        val bucket = positionBucket(positionMs)
        return memoryCache.get("v|$uriString|$bucket|$widthPx")
    }

    fun lastVideoFrame(uriString: String, widthPx: Int = 320): Bitmap? =
        lastVideoKey.get("$uriString|$widthPx")?.let { memoryCache.get(it) }

    suspend fun cachedPoster(uri: String): Bitmap? = withContext(Dispatchers.IO) {
        lastVideoFrame(uri) ?: readDiskCache("v|$uri|0|320")
    }

    fun peekAudioMemory(uriString: String, maxPx: Int = 360): Bitmap? =
        memoryCache.get("a|$uriString|$maxPx")

    suspend fun loadVideoThumbnail(
        uriString: String,
        positionMs: Long = 0L,
        widthPx: Int = 320,
        heightPx: Int = 180,
    ): Bitmap? {
        val uri = Uri.parse(uriString)
        val scheme = uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https" || scheme == "rtsp") return null

        val bucket = (positionMs.coerceAtLeast(0L) / POSITION_BUCKET_MS)
        val cacheKey = "v|$uriString|$bucket|$widthPx"
        memoryCache.get(cacheKey)?.let { return it }

        return withContext(decodeDispatcher) {
            memoryCache.get(cacheKey)?.let { return@withContext it }

            // Tier 2: Disk cache lookup
            readDiskCache(cacheKey)?.let { diskBmp ->
                memoryCache.put(cacheKey, diskBmp)
                lastVideoKey.put("$uriString|$widthPx", cacheKey)
                return@withContext diskBmp
            }

            // Tier 3: Extract non-black frame
            val extracted = extractBestVideoFrame(uri, positionMs, widthPx, heightPx)
            if (extracted != null) {
                memoryCache.put(cacheKey, extracted)
                lastVideoKey.put("$uriString|$widthPx", cacheKey)
                writeDiskCache(cacheKey, extracted)
            }
            extracted
        }
    }

    suspend fun loadAudioArt(uriString: String, maxPx: Int = 360): Bitmap? {
        val cacheKey = "a|$uriString|$maxPx"
        memoryCache.get(cacheKey)?.let { return it }
        return withContext(decodeDispatcher) {
            memoryCache.get(cacheKey)?.let { return@withContext it }
            readDiskCache(cacheKey)?.let {
                memoryCache.put(cacheKey, it)
                return@withContext it
            }
            val bmp = extractAlbumArt(Uri.parse(uriString), maxPx)
            if (bmp != null) {
                memoryCache.put(cacheKey, bmp)
                writeDiskCache(cacheKey, bmp)
            }
            bmp
        }
    }

    /** Evicts in-memory bitmaps on Android memory pressure or app backgrounding. */
    fun trimMemory(aggressive: Boolean) {
        if (aggressive) memoryCache.evictAll()
        else memoryCache.trimToSize(maxCacheBytes / 3)
    }

    /** Clears both memory and disk thumbnail caches (Settings -> General). */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        memoryCache.evictAll()
        lastVideoKey.evictAll()
        diskDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun extractBestVideoFrame(uri: Uri, posMs: Long, w: Int, h: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val candidates = LinkedHashSet<Long>()
            if (posMs > 1000L) {
                candidates += posMs
                candidates += (posMs - 3000L).coerceAtLeast(0L)
                candidates += posMs + 3000L
                candidates += (posMs - 8000L).coerceAtLeast(0L)
            }
            if (durMs > 0L) {
                candidates += (durMs * 0.10).toLong().coerceAtMost(30_000L)
                candidates += durMs / 4L
                candidates += durMs / 2L
                candidates += durMs * 3L / 4L
            }
            candidates += 1000L
            candidates += 5000L
            candidates += 0L

            var blackCount = 0
            for (tMs in candidates) {
                val safeMs = if (durMs > 0L) tMs.coerceIn(0L, (durMs - 400L).coerceAtLeast(0L)) else tMs.coerceAtLeast(0L)
                val frame = decodeScaledFrame(retriever, safeMs * 1000L, w, h) ?: continue
                if (!isBlackFrame(frame)) return toRgb565(frame)
                frame.recycle()
                blackCount++
                if (blackCount >= 7) break
            }
        } catch (_: Throwable) {
            // Fall through to MediaStore thumbnail
        } finally {
            runCatching { retriever.release() }
        }

        return loadMediaStoreFallback(uri, w, h)
    }

    private fun decodeScaledFrame(r: MediaMetadataRetriever, timeUs: Long, w: Int, h: Int): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 27) {
            r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, w, h)
        } else {
            r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { full ->
                val targetH = (full.height * w.toFloat() / full.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(full, w, targetH, true)
                if (scaled !== full) full.recycle()
                scaled
            }
        }
    } catch (_: Throwable) {
        null
    }

    private fun loadMediaStoreFallback(uri: Uri, w: Int, h: Int): Bitmap? = try {
        val bmp = if (Build.VERSION.SDK_INT >= 29) {
            context.contentResolver.loadThumbnail(uri, Size(w, h), null)
        } else {
            val id = ContentUris.parseId(uri)
            @Suppress("DEPRECATION")
            MediaStore.Video.Thumbnails.getThumbnail(
                context.contentResolver,
                id,
                MediaStore.Video.Thumbnails.MINI_KIND,
                null,
            )
        }
        if (bmp != null && !isBlackFrame(bmp)) toRgb565(bmp) else { bmp?.recycle(); null }
    } catch (_: Throwable) {
        null
    }

    private fun extractAlbumArt(uri: Uri, maxPx: Int): Bitmap? = try {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val bytes = r.embeddedPicture ?: return null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            var sample = 1
            while (opts.outWidth / (sample * 2) >= maxPx && opts.outHeight / (sample * 2) >= maxPx) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })
        } finally {
            r.release()
        }
    } catch (_: Throwable) {
        null
    }

    private fun diskFile(cacheKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(cacheKey.toByteArray())
        val name = digest.take(16).joinToString("") { "%02x".format(it) } + ".jpg"
        return File(diskDir, name)
    }

    private fun readDiskCache(cacheKey: String): Bitmap? = runCatching {
        val f = diskFile(cacheKey)
        if (!f.exists()) return@runCatching null
        f.setLastModified(System.currentTimeMillis())
        BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }.getOrNull()

    private fun writeDiskCache(cacheKey: String, bmp: Bitmap) {
        runCatching {
            val f = diskFile(cacheKey)
            FileOutputStream(f).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 82, out) }
            if (diskWriteCounter.incrementAndGet() % 25 == 0) trimDiskCacheIfNeeded()
        }
    }

    private fun trimDiskCacheIfNeeded() {
        val files = diskDir.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_DISK_BYTES) return
        files.sortedBy { it.lastModified() }.forEach { f ->
            if (total <= TARGET_DISK_BYTES) return
            total -= f.length()
            f.delete()
        }
    }

    private fun toRgb565(src: Bitmap): Bitmap {
        if (src.config == Bitmap.Config.RGB_565) return src
        val copy = runCatching { src.copy(Bitmap.Config.RGB_565, false) }.getOrNull()
        if (copy != null) {
            src.recycle()
            return copy
        }
        return src
    }

    companion object {
        private const val POSITION_BUCKET_MS = 5_000L
        private const val MAX_DISK_BYTES = 64L * 1024L * 1024L
        private const val TARGET_DISK_BYTES = 48L * 1024L * 1024L

        /** Fast 24x14 downsampled luminance check: true if frame is almost completely black. */
        fun isBlackFrame(bitmap: Bitmap): Boolean {
            val sample = Bitmap.createScaledBitmap(bitmap, 24, 14, false)
            val pixels = IntArray(24 * 14)
            sample.getPixels(pixels, 0, 24, 0, 0, 24, 14)
            if (sample !== bitmap) sample.recycle()
            var sum = 0L
            var maxLuma = 0
            for (c in pixels) {
                val luma = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                sum += luma
                if (luma > maxLuma) maxLuma = luma
            }
            val mean = sum / pixels.size
            return mean < 14L && maxLuma < 60
        }
    }
}
