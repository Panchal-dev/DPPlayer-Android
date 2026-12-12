package org.dpplayer.android.core.network.smb

import org.dpplayer.android.core.model.NetworkConnection
import org.dpplayer.android.core.model.RemoteMediaNode
import org.dpplayer.android.core.network.util.MediaFileFilter
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbShareFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * SMB2 / SMB3 LAN client powered by SMBJ.
 * Handles directory browsing and random-access byte-range streaming for ExoPlayer seeking.
 */
class SmbBrowserClient {

    private fun buildConfig(timeoutSec: Long = 20L): SmbConfig = SmbConfig.builder()
        .withTimeout(timeoutSec, TimeUnit.SECONDS)
        .withSoTimeout(timeoutSec * 2L, TimeUnit.SECONDS)
        .build()

    private fun authFor(conn: NetworkConnection): AuthenticationContext {
        if (conn.username.isBlank()) return AuthenticationContext.anonymous()
        val domain = conn.username.substringBefore('\\', "")
        val user = conn.username.substringAfter('\\')
        return AuthenticationContext(user, conn.password.toCharArray(), domain)
    }

    /**
     * Lists folders and playable media files inside [relativeDir] of [conn.shareOrPath].
     */
    suspend fun listDirectory(
        conn: NetworkConnection,
        relativeDir: String = "",
    ): List<RemoteMediaNode> = withContext(Dispatchers.IO) {
        val shareName = conn.shareOrPath.trim().trim('/', '\\')
        require(shareName.isNotEmpty()) { "SMB share name is required (e.g. Videos or Movies)" }

        val cleanDir = relativeDir.trim().replace('/', '\\').trim('\\')
        val out = ArrayList<RemoteMediaNode>()

        SMBClient(buildConfig()).use { client ->
            client.connect(conn.host, conn.port.takeIf { it > 0 } ?: 445).use { connection ->
                val session = connection.authenticate(authFor(conn))
                (session.connectShare(shareName) as DiskShare).use { share ->
                    val entries = share.list(cleanDir)
                    for (info in entries) {
                        val name = info.fileName ?: continue
                        if (name == "." || name == "..") continue
                        val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                        if (!isDir && !MediaFileFilter.isPlayableMedia(name)) continue
                        val childPath = if (cleanDir.isEmpty()) name else "$cleanDir\\$name"
                        out += RemoteMediaNode(
                            name = name,
                            path = childPath,
                            streamUrl = "smb://${conn.host}/$shareName/${childPath.replace('\\', '/')}",
                            isDirectory = isDir,
                            sizeBytes = if (isDir) 0L else info.endOfFile,
                            lastModifiedMs = info.changeTime.toEpochMillis(),
                            mimeType = if (isDir) "" else MediaFileFilter.guessMimeType(name),
                        )
                    }
                }
            }
        }
        out.sortedWith(compareByDescending<RemoteMediaNode> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /** Queries exact file size for HTTP Content-Length / Range headers. */
    fun getFileSize(conn: NetworkConnection, filePath: String): Long {
        val shareName = conn.shareOrPath.trim().trim('/', '\\')
        val smbPath = filePath.replace('/', '\\').trim('\\')
        SMBClient(buildConfig()).use { client ->
            client.connect(conn.host, conn.port.takeIf { it > 0 } ?: 445).use { connection ->
                val session = connection.authenticate(authFor(conn))
                (session.connectShare(shareName) as DiskShare).use { share ->
                    return share.getFileInformation(smbPath).standardInformation.endOfFile
                }
            }
        }
    }

    /** Streams bytes [startOffset..endInclusive] directly into the local proxy socket OutputStream. */
    fun streamRange(
        conn: NetworkConnection,
        filePath: String,
        startOffset: Long,
        endInclusive: Long,
        output: OutputStream,
    ) {
        val shareName = conn.shareOrPath.trim().trim('/', '\\')
        val smbPath = filePath.replace('/', '\\').trim('\\')
        SMBClient(buildConfig()).use { client ->
            client.connect(conn.host, conn.port.takeIf { it > 0 } ?: 445).use { connection ->
                val session = connection.authenticate(authFor(conn))
                (session.connectShare(shareName) as DiskShare).use { share ->
                    val smbFile: SmbShareFile = share.openFile(
                        smbPath,
                        EnumSet.of(AccessMask.FILE_READ_DATA),
                        null,
                        SMB2ShareAccess.ALL,
                        SMB2CreateDisposition.FILE_OPEN,
                        EnumSet.of(SMB2CreateOptions.FILE_RANDOM_ACCESS),
                    )
                    smbFile.use { f ->
                        val buffer = ByteArray(64 * 1024)
                        var offset = startOffset
                        var remaining = (endInclusive - startOffset + 1L).coerceAtLeast(0L)
                        while (remaining > 0L) {
                            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                            val read = f.read(buffer, offset, 0, toRead)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            offset += read
                            remaining -= read
                        }
                        output.flush()
                    }
                }
            }
        }
    }
}
