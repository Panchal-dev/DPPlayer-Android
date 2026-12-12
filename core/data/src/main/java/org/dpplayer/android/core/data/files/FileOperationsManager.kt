package org.dpplayer.android.core.data.files

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.dpplayer.android.core.data.db.TrashDao
import org.dpplayer.android.core.data.db.TrashItemEntity
import org.dpplayer.android.core.data.logging.AppErrorLogger
import org.dpplayer.android.core.data.media.MediaLibraryRepository
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.model.FolderModel
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.MediaProperties
import org.dpplayer.android.core.model.TrashItemModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import java.io.File
import java.io.FileOutputStream

sealed class FileOpResult {
    data class Success(val message: String) : FileOpResult()
    /**
     * [isDeleteConsent] == true means Android's createDeleteRequest ALREADY deletes the file when user taps ALLOW!
     * Therefore, on RESULT_OK we MUST ONLY run post-delete cleanup (never retry createDeleteRequest -> prevents crash).
     */
    data class NeedsUserConsent(
        val intentSender: IntentSender,
        val isDeleteConsent: Boolean = false,
        val affectedUris: List<String> = emptyList(),
    ) : FileOpResult()
    data class Failure(val reason: String) : FileOpResult()
}

/**
 * Full MX Player File Management Engine:
 *  - Uses All Files Access (MANAGE_EXTERNAL_STORAGE) when granted for ZERO per-video popups!
 *  - Safe Scoped Storage fallback (createDeleteRequest / createWriteRequest) with ZERO retry-crash!
 *  - Logs any unexpected failures to AppErrorLogger for fast bug fixing.
 */
class FileOperationsManager(
    private val context: Context,
    private val trashDao: TrashDao,
    private val playbackRepo: PlaybackDataRepository,
    private val libraryRepo: MediaLibraryRepository,
) {
    private val trashDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "dp_recycle_bin").apply {
            mkdirs()
            val nomedia = File(this, ".nomedia")
            if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        }

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    fun observeRecycleBin(): Flow<List<TrashItemModel>> =
        trashDao.observeAll().map { rows ->
            rows.map {
                TrashItemModel(
                    id = it.id,
                    originalUri = it.originalUri,
                    trashFilePath = it.trashFilePath,
                    displayName = it.displayName,
                    originalFolder = it.originalFolder,
                    sizeBytes = it.sizeBytes,
                    durationMs = it.durationMs,
                    isAudio = it.isAudio,
                    deletedAtMs = it.deletedAtMs,
                    expiresAtMs = it.expiresAtMs,
                )
            }
        }

    fun createWriteConsent(uris: List<Uri>): IntentSender? = runCatching {
        if (Build.VERSION.SDK_INT >= 30 && uris.isNotEmpty()) {
            MediaStore.createWriteRequest(context.contentResolver, uris).intentSender
        } else null
    }.onFailure {
        AppErrorLogger.logError("FileOps", "createWriteConsent failed", it)
    }.getOrNull()

    fun createDeleteConsent(uris: List<Uri>): IntentSender? = runCatching {
        if (Build.VERSION.SDK_INT >= 30 && uris.isNotEmpty()) {
            MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        } else null
    }.onFailure {
        AppErrorLogger.logError("FileOps", "createDeleteConsent failed", it)
    }.getOrNull()

    /** Called after Android's createDeleteRequest completes with RESULT_OK (file is already deleted by OS). */
    suspend fun finalizeDeletedUris(uris: List<String>) = withContext(Dispatchers.IO) {
        uris.forEach { u -> runCatching { playbackRepo.removeFromHistory(u) } }
        libraryRepo.refreshNow()
    }

    suspend fun renameItem(item: MediaItemModel, newBaseName: String): FileOpResult = withContext(Dispatchers.IO) {
        val clean = newBaseName.trim()
        if (clean.isEmpty()) return@withContext FileOpResult.Failure("Name cannot be empty")
        val ext = if (item.title.contains('.')) "." + item.title.substringAfterLast('.') else ""
        val finalName = if (clean.endsWith(ext, ignoreCase = true)) clean else clean + ext
        val uri = Uri.parse(item.uri)

        // Direct rename when All Files Access is granted (zero system dialog)
        if (hasAllFilesAccess()) {
            val physical = resolvePhysicalFile(uri)
            if (physical != null && physical.exists()) {
                val dest = File(physical.parentFile, finalName)
                val renamed = runCatching { physical.renameTo(dest) }.getOrDefault(false)
                if (renamed) {
                    runCatching {
                        val cv = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, finalName) }
                        context.contentResolver.update(uri, cv, null, null)
                    }
                    scanPathsAndAwait(listOf(physical.absolutePath, dest.absolutePath))
                    libraryRepo.refreshNow()
                    return@withContext FileOpResult.Success("Renamed to $finalName")
                }
            }
        }

        try {
            val cv = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, finalName) }
            val updated = context.contentResolver.update(uri, cv, null, null)
            if (updated > 0) {
                libraryRepo.refreshNow()
                FileOpResult.Success("Renamed to $finalName")
            } else {
                FileOpResult.Failure("System refused rename for this file")
            }
        } catch (_: SecurityException) {
            val sender = createWriteConsent(listOf(uri))
            if (sender != null) FileOpResult.NeedsUserConsent(sender, isDeleteConsent = false, affectedUris = listOf(item.uri))
            else FileOpResult.Failure("Permission required to rename")
        } catch (e: Exception) {
            AppErrorLogger.logError("FileOps", "renameItem failed for ${item.title}", e)
            FileOpResult.Failure(e.message ?: "Rename failed")
        }
    }

    suspend fun transferItems(
        items: List<MediaItemModel>,
        targetDirPath: String,
        move: Boolean,
    ): FileOpResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext FileOpResult.Failure("No items selected")
        val targetDir = File(targetDirPath).apply { mkdirs() }
        var okCount = 0
        val movedSourceItems = ArrayList<MediaItemModel>()

        val directAllFiles = hasAllFilesAccess()
        val movedScanPaths = ArrayList<String>()
        for (item in items) {
            val srcUri = Uri.parse(item.uri)
            if (move && directAllFiles) {
                val srcFile = resolvePhysicalFile(srcUri)
                if (srcFile != null && srcFile.exists()) {
                    if (srcFile.parentFile?.absolutePath == targetDir.absolutePath) {
                        okCount++
                        continue
                    }
                    val dstFile = resolveUniqueDestFile(targetDir, srcFile.name)
                    if (runCatching { srcFile.renameTo(dstFile) }.getOrDefault(false)) {
                        runCatching { context.contentResolver.delete(srcUri, null, null) }
                        movedScanPaths += srcFile.absolutePath
                        movedScanPaths += dstFile.absolutePath
                        okCount++
                        continue
                    }
                }
            }
            val copied = copyToTargetFolder(srcUri, item.title, item.mimeType, item.isAudio, targetDir)
            if (copied) {
                okCount++
                if (move) movedSourceItems += item
            }
        }
        if (movedScanPaths.isNotEmpty()) {
            scanPathsAndAwait(movedScanPaths)
        }

        if (move && movedSourceItems.isNotEmpty()) {
            val remainingForConsent = deleteSourceItemsDirectly(movedSourceItems)
            if (remainingForConsent.isNotEmpty()) {
                libraryRepo.refreshNow()
                val sender = createDeleteConsent(remainingForConsent.map { Uri.parse(it.uri) })
                if (sender != null) {
                    return@withContext FileOpResult.NeedsUserConsent(
                        intentSender = sender,
                        isDeleteConsent = true,
                        affectedUris = remainingForConsent.map { it.uri },
                    )
                }
            }
        }

        libraryRepo.refreshNow()
        if (okCount > 0) {
            FileOpResult.Success("${if (move) "Moved" else "Copied"} $okCount item(s)")
        } else {
            AppErrorLogger.logError("FileOps", "transferItems failed (move=$move, count=${items.size})")
            FileOpResult.Failure("Could not ${if (move) "move" else "copy"} selected item(s)")
        }
    }

    fun createSubfolder(parentPath: String, folderName: String): Result<File> = runCatching {
        val clean = folderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        require(clean.isNotEmpty()) { "Folder name cannot be empty" }
        val dir = File(parentPath, clean)
        if (!dir.exists() && !dir.mkdirs()) error("Could not create folder")
        dir
    }

    suspend fun moveToRecycleBin(items: List<MediaItemModel>, retentionDays: Int = 30): FileOpResult =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext FileOpResult.Failure("No items selected")
            val now = System.currentTimeMillis()
            val expiresAt = now + retentionDays.coerceIn(1, 90) * 86_400_000L
            val archivedItems = ArrayList<MediaItemModel>()

            val directAllFiles = hasAllFilesAccess()
            val alreadyMovedDirectly = HashSet<String>()
            val scanPaths = ArrayList<String>()
            for (item in items) {
                val srcUri = Uri.parse(item.uri)
                val destFile = File(trashDir, "${now}_${item.id}_${sanitizeFilename(item.title)}")
                var archived = false
                if (directAllFiles) {
                    val srcPhysical = resolvePhysicalFile(srcUri)
                    if (srcPhysical != null && srcPhysical.exists() && runCatching { srcPhysical.renameTo(destFile) }.getOrDefault(false)) {
                        archived = true
                        alreadyMovedDirectly += item.uri
                        runCatching { context.contentResolver.delete(srcUri, null, null) }
                        scanPaths += srcPhysical.absolutePath
                    }
                }
                if (!archived) {
                    archived = runCatching {
                        context.contentResolver.openInputStream(srcUri)?.use { input ->
                            FileOutputStream(destFile).use { output -> input.copyTo(output) }
                        } != null
                    }.onFailure {
                        AppErrorLogger.logError("RecycleBin", "Failed copying ${item.title} to trash", it)
                    }.getOrDefault(false)
                }

                if (archived) {
                    trashDao.insert(
                        TrashItemEntity(
                            originalUri = item.uri,
                            trashFilePath = destFile.absolutePath,
                            displayName = item.title,
                            originalFolder = item.relativePath.ifBlank { item.folderName },
                            sizeBytes = destFile.length().takeIf { it > 0L } ?: item.sizeBytes,
                            durationMs = item.durationMs,
                            isAudio = item.isAudio,
                            deletedAtMs = now,
                            expiresAtMs = expiresAt,
                        )
                    )
                    archivedItems += item
                    playbackRepo.removeFromHistory(item.uri)
                }
            }
            if (scanPaths.isNotEmpty()) {
                scanPathsAndAwait(scanPaths)
            }

            if (archivedItems.isEmpty()) return@withContext FileOpResult.Failure("Could not move to Recycle Bin")

            val toDeleteAfterCopy = archivedItems.filter { it.uri !in alreadyMovedDirectly }
            val remainingForConsent = if (toDeleteAfterCopy.isEmpty()) emptyList() else deleteSourceItemsDirectly(toDeleteAfterCopy)
            libraryRepo.refreshNow()
            if (remainingForConsent.isNotEmpty()) {
                val sender = createDeleteConsent(remainingForConsent.map { Uri.parse(it.uri) })
                if (sender != null) {
                    return@withContext FileOpResult.NeedsUserConsent(
                        intentSender = sender,
                        isDeleteConsent = true,
                        affectedUris = remainingForConsent.map { it.uri },
                    )
                }
            }
            FileOpResult.Success("Moved ${archivedItems.size} item(s) to Recycle Bin")
        }

    suspend fun restoreFromRecycleBin(trashId: Long): FileOpResult = withContext(Dispatchers.IO) {
        val row = trashDao.getById(trashId) ?: return@withContext FileOpResult.Failure("Item not found")
        val f = File(row.trashFilePath)
        if (!f.exists()) {
            trashDao.deleteById(trashId)
            return@withContext FileOpResult.Failure("Archived file is missing")
        }
        val relTarget = row.originalFolder.takeIf { it.isNotBlank() }
            ?: if (row.isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        var restored = false
        if (hasAllFilesAccess()) {
            val primaryRoot = Environment.getExternalStorageDirectory()
            if (primaryRoot != null) {
                val targetDir = if (relTarget.startsWith("/")) File(relTarget) else File(primaryRoot, relTarget)
                targetDir.mkdirs()
                val destFile = resolveUniqueDestFile(targetDir, row.displayName)
                if (runCatching { f.renameTo(destFile) }.getOrDefault(false)) {
                    restored = true
                    scanPathsAndAwait(listOf(destFile.absolutePath))
                }
            }
        }
        if (!restored) {
            restored = insertFileIntoMediaStore(f, row.displayName, row.isAudio, relTarget)
            if (restored) f.delete()
        }
        if (restored) {
            trashDao.deleteById(trashId)
            libraryRepo.refreshNow()
            FileOpResult.Success("Restored ${row.displayName}")
        } else {
            AppErrorLogger.logError("RecycleBin", "Restore failed for ${row.displayName}")
            FileOpResult.Failure("Restore failed")
        }
    }

    suspend fun deleteFromRecycleBin(trashId: Long) = withContext(Dispatchers.IO) {
        trashDao.getById(trashId)?.let { row ->
            runCatching { File(row.trashFilePath).delete() }
            trashDao.deleteById(trashId)
        }
    }

    suspend fun emptyRecycleBin() = withContext(Dispatchers.IO) {
        trashDir.listFiles()?.forEach { runCatching { it.delete() } }
        trashDao.clearAll()
    }

    suspend fun purgeExpiredRecycleBin() = withContext(Dispatchers.IO) {
        val expired = trashDao.getExpired(System.currentTimeMillis())
        expired.forEach { row ->
            runCatching { File(row.trashFilePath).delete() }
            trashDao.deleteById(row.id)
        }
    }

    suspend fun permanentlyDeleteItems(items: List<MediaItemModel>): FileOpResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext FileOpResult.Failure("No items selected")

        // 1. Try direct instant deletion first (works with ZERO prompts when All Files Access is enabled!)
        val remainingForConsent = deleteSourceItemsDirectly(items)
        val directlyDeleted = items.size - remainingForConsent.size

        if (remainingForConsent.isEmpty()) {
            libraryRepo.refreshNow()
            return@withContext FileOpResult.Success("Permanently deleted $directlyDeleted item(s)")
        }

        // 2. Fallback on Android 11+ when All Files Access is NOT granted yet (safe, zero-crash consent flow)
        if (Build.VERSION.SDK_INT >= 30) {
            val sender = createDeleteConsent(remainingForConsent.map { Uri.parse(it.uri) })
            if (sender != null) {
                return@withContext FileOpResult.NeedsUserConsent(
                    intentSender = sender,
                    isDeleteConsent = true,
                    affectedUris = remainingForConsent.map { it.uri },
                )
            }
        }

        libraryRepo.refreshNow()
        if (directlyDeleted > 0) FileOpResult.Success("Permanently deleted $directlyDeleted item(s)")
        else FileOpResult.Failure("Delete failed — enable All Files Access in Settings for instant delete")
    }

    /**
     * Attempts instant direct deletion via File.delete() (when MANAGE_EXTERNAL_STORAGE is granted)
     * or ContentResolver.delete(). Returns ONLY items that still require OS MediaStore consent.
     */
    private suspend fun deleteSourceItemsDirectly(items: List<MediaItemModel>): List<MediaItemModel> {
        val needsConsent = ArrayList<MediaItemModel>()
        val hasAllAccess = hasAllFilesAccess()

        for (item in items) {
            val uri = Uri.parse(item.uri)
            var deleted = false

            if (hasAllAccess) {
                val physical = resolvePhysicalFile(uri)
                if (physical != null && physical.exists()) {
                    deleted = runCatching { physical.delete() }.getOrDefault(false)
                    if (deleted) {
                        runCatching { context.contentResolver.delete(uri, null, null) }
                        MediaScannerConnection.scanFile(context, arrayOf(physical.absolutePath), null, null)
                    }
                }
            }

            if (!deleted) {
                try {
                    deleted = context.contentResolver.delete(uri, null, null) > 0
                } catch (_: SecurityException) {
                    deleted = false
                } catch (e: Exception) {
                    AppErrorLogger.logError("FileOps", "deleteSourceItemsDirectly failed for ${item.title}", e)
                    deleted = false
                }
            }

            if (deleted) {
                playbackRepo.removeFromHistory(item.uri)
            } else {
                needsConsent += item
            }
        }
        return needsConsent
    }

    private fun resolvePhysicalFile(uri: Uri): File? = runCatching {
        if (uri.scheme == "file") return@runCatching uri.path?.let { File(it) }
        @Suppress("DEPRECATION")
        val col = MediaStore.MediaColumns.DATA
        context.contentResolver.query(uri, arrayOf(col), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val p = c.getString(0)
                if (!p.isNullOrBlank()) File(p) else null
            } else null
        }
    }.getOrNull()

    fun propertiesForFolder(folder: FolderModel): MediaProperties = MediaProperties(
        title = folder.name,
        path = folder.path.ifBlank { "/storage/emulated/0/${folder.name}" },
        folderName = folder.name,
        sizeBytes = folder.totalSizeBytes,
        durationMs = folder.totalDurationMs,
        dateModifiedSec = folder.latestAddedSec,
        itemCount = folder.itemCount,
        isFolder = true,
    )

    fun propertiesForItem(item: MediaItemModel): MediaProperties = MediaProperties(
        title = item.title,
        path = item.relativePath.ifBlank { item.uri },
        folderName = item.folderName,
        sizeBytes = item.sizeBytes,
        durationMs = item.durationMs,
        width = item.width,
        height = item.height,
        dateModifiedSec = item.dateModifiedSec.takeIf { it > 0L } ?: item.dateAddedSec,
        itemCount = 1,
        isFolder = false,
    )

    private fun copyToTargetFolder(
        srcUri: Uri,
        fileName: String,
        mimeType: String,
        isAudio: Boolean,
        targetDir: File,
    ): Boolean = runCatching {
        val primaryRoot = Environment.getExternalStorageDirectory()?.absolutePath ?: ""
        val relPath = if (primaryRoot.isNotEmpty() && targetDir.absolutePath.startsWith(primaryRoot)) {
            targetDir.absolutePath.removePrefix(primaryRoot).trimStart(File.separatorChar)
        } else {
            ""
        }
        if (Build.VERSION.SDK_INT >= 29 && relPath.isNotEmpty() && !hasAllFilesAccess()) {
            val collection = if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType.ifBlank { if (isAudio) "audio/*" else "video/*" })
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            }
            val destUri = context.contentResolver.insert(collection, cv) ?: return@runCatching false
            context.contentResolver.openInputStream(srcUri)?.use { input ->
                context.contentResolver.openOutputStream(destUri)?.use { output -> input.copyTo(output) }
            }
            true
        } else {
            val outFile = resolveUniqueDestFile(targetDir, fileName)
            context.contentResolver.openInputStream(srcUri)?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            }
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), null, null)
            true
        }
    }.onFailure {
        AppErrorLogger.logError("FileOps", "copyToTargetFolder failed for $fileName", it)
    }.getOrDefault(false)

    private fun insertFileIntoMediaStore(src: File, displayName: String, isAudio: Boolean, relPath: String): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val collection = if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, if (isAudio) "audio/*" else "video/*")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                }
                val destUri = context.contentResolver.insert(collection, cv) ?: return@runCatching false
                src.inputStream().use { input ->
                    context.contentResolver.openOutputStream(destUri)?.use { output -> input.copyTo(output) }
                }
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStorageDirectory(), relPath).apply { mkdirs() }
                val dest = File(dir, displayName)
                src.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null, null)
                true
            }
        }.onFailure {
            AppErrorLogger.logError("FileOps", "insertFileIntoMediaStore failed for $displayName", it)
        }.getOrDefault(false)

    private fun resolveUniqueDestFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = candidate.nameWithoutExtension
        val ext = if (candidate.extension.isNotEmpty()) ".${candidate.extension}" else ""
        var n = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_($n)$ext")
            n++
        }
        return candidate
    }

    /** Awaits MediaScanner indexing (bounded to 1.5s) so moved/renamed/restored files appear immediately. */
    private suspend fun scanPathsAndAwait(paths: List<String>, timeoutMs: Long = 1_500L) {
        val distinct = paths.filter { it.isNotBlank() }.distinct()
        if (distinct.isEmpty()) return
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Unit> { cont ->
                val remaining = AtomicInteger(distinct.size)
                MediaScannerConnection.scanFile(context, distinct.toTypedArray(), null) { _, _ ->
                    if (remaining.decrementAndGet() <= 0 && cont.isActive) {
                        cont.resume(Unit)
                    }
                }
            }
        }
    }

    private fun sanitizeFilename(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
}
