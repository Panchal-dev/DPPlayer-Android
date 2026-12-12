@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media.workers

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

/**
 * WorkManager worker for MX "Cut" (Trim Video):
 * Survives screen rotation & Activity closing with zero Activity leaks.
 * Saves output to Movies/My Cropped and Trimmed Videos.
 */
class MediaCutWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uriStr = inputData.getString(KEY_URI) ?: return Result.failure(errData("Missing video URI"))
        val title = inputData.getString(KEY_TITLE) ?: "video"
        val startMs = inputData.getLong(KEY_START_MS, 0L)
        val endMs = inputData.getLong(KEY_END_MS, 0L)
        if (endMs <= startMs) return Result.failure(errData("Invalid trim range"))

        val tmpFile = File(applicationContext.cacheDir, "cut_${System.currentTimeMillis()}.mp4")
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(uriStr))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()

        val exportErr = runTransformer(
            context = applicationContext,
            editedItem = EditedMediaItem.Builder(mediaItem).build(),
            outputPath = tmpFile.absolutePath,
            audioOnly = false,
        )

        if (exportErr != null) {
            tmpFile.delete()
            return Result.failure(errData("Trim failed: $exportErr"))
        }

        val safeBase = title.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._ -]"), "_").take(64)
        val outName = "${safeBase}_cut_${System.currentTimeMillis()}.mp4"
        val saved = saveToPublicMediaStore(
            context = applicationContext,
            sourceFile = tmpFile,
            displayName = outName,
            mimeType = "video/mp4",
            isAudio = false,
            relativeFolder = Environment.DIRECTORY_MOVIES + "/My Cropped and Trimmed Videos",
        )
        tmpFile.delete()

        return if (saved) {
            Result.success(Data.Builder().putString(KEY_OUTPUT_NAME, outName).build())
        } else {
            Result.failure(errData("Could not save trimmed video"))
        }
    }

    companion object {
        const val KEY_URI = "uri"
        const val KEY_TITLE = "title"
        const val KEY_START_MS = "start_ms"
        const val KEY_END_MS = "end_ms"
        const val KEY_OUTPUT_NAME = "output_name"
        const val KEY_ERROR = "error"
    }
}

/**
 * WorkManager worker for MX "Convert to MP3 / Extract Audio":
 * Uses Media3 Transformer with setRemoveVideo(true) + AAC audio container (.m4a) so extraction
 * is hardware-accelerated on Snapdragon 662 and playable everywhere (saved to Music/DP Player Audio).
 */
class ConvertToAudioWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uriStr = inputData.getString(MediaCutWorker.KEY_URI) ?: return Result.failure(errData("Missing video URI"))
        val title = inputData.getString(MediaCutWorker.KEY_TITLE) ?: "audio"

        val tmpFile = File(applicationContext.cacheDir, "audio_${System.currentTimeMillis()}.m4a")
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(uriStr)))
            .setRemoveVideo(true)
            .build()

        val exportErr = runTransformer(
            context = applicationContext,
            editedItem = edited,
            outputPath = tmpFile.absolutePath,
            audioOnly = true,
        )

        if (exportErr != null) {
            tmpFile.delete()
            return Result.failure(errData("Audio extraction failed: $exportErr"))
        }

        val safeBase = title.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._ -]"), "_").take(64)
        val outName = "${safeBase}_audio_${System.currentTimeMillis()}.m4a"
        val saved = saveToPublicMediaStore(
            context = applicationContext,
            sourceFile = tmpFile,
            displayName = outName,
            mimeType = "audio/mp4",
            isAudio = true,
            relativeFolder = Environment.DIRECTORY_MUSIC + "/DP Player Audio",
        )
        tmpFile.delete()

        return if (saved) {
            Result.success(Data.Builder().putString(MediaCutWorker.KEY_OUTPUT_NAME, outName).build())
        } else {
            Result.failure(errData("Could not save extracted audio"))
        }
    }
}

private fun errData(msg: String): Data = Data.Builder().putString(MediaCutWorker.KEY_ERROR, msg).build()

private suspend fun runTransformer(
    context: Context,
    editedItem: EditedMediaItem,
    outputPath: String,
    audioOnly: Boolean,
): String? = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { cont ->
        val builder = Transformer.Builder(context)
        if (audioOnly) {
            builder.setAudioMimeType(MimeTypes.AUDIO_AAC)
        }
        val transformer = builder.addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                if (cont.isActive) cont.resume(null)
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException,
            ) {
                if (cont.isActive) cont.resume(exportException.errorCodeName)
            }
        }).build()

        cont.invokeOnCancellation { runCatching { transformer.cancel() } }
        transformer.start(editedItem, outputPath)
    }
}

private fun saveToPublicMediaStore(
    context: Context,
    sourceFile: File,
    displayName: String,
    mimeType: String,
    isAudio: Boolean,
    relativeFolder: String,
): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 29) {
        val collection = if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
        }
        val uri = context.contentResolver.insert(collection, cv) ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
        }
        true
    } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStorageDirectory(), relativeFolder).apply { mkdirs() }
        val outFile = File(dir, displayName)
        sourceFile.copyTo(outFile, overwrite = true)
        MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
        true
    }
}.getOrDefault(false)

/** Clean scheduler injected via Koin for enqueuing Cut & Convert-to-Audio jobs. */
class MediaTransformScheduler(private val context: Context) {

    fun enqueueCut(uri: String, title: String, startMs: Long, endMs: Long): UUID {
        val req = OneTimeWorkRequestBuilder<MediaCutWorker>()
            .setInputData(
                Data.Builder()
                    .putString(MediaCutWorker.KEY_URI, uri)
                    .putString(MediaCutWorker.KEY_TITLE, title)
                    .putLong(MediaCutWorker.KEY_START_MS, startMs)
                    .putLong(MediaCutWorker.KEY_END_MS, endMs)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueue(req)
        return req.id
    }

    fun enqueueExtractAudio(uri: String, title: String): UUID {
        val req = OneTimeWorkRequestBuilder<ConvertToAudioWorker>()
            .setInputData(
                Data.Builder()
                    .putString(MediaCutWorker.KEY_URI, uri)
                    .putString(MediaCutWorker.KEY_TITLE, title)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueue(req)
        return req.id
    }

    fun observeJob(id: UUID): Flow<WorkInfo?> = WorkManager.getInstance(context).getWorkInfoByIdFlow(id)
}
