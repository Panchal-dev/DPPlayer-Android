package org.dpplayer.android.core.network.ftp

import org.dpplayer.android.core.model.NetworkConnection
import org.dpplayer.android.core.model.RemoteMediaNode
import org.dpplayer.android.core.network.util.MediaFileFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPSClient
import java.io.OutputStream

/**
 * FTP & FTPS LAN client powered by Apache Commons-Net.
 * Supports passive binary browsing and REST-offset streaming for seekable video playback.
 */
class FtpBrowserClient {

    private fun openClient(conn: NetworkConnection): FTPClient {
        val client = if (conn.useTls) FTPSClient(false) else FTPClient()
        client.connectTimeout = 15_000
        client.defaultTimeout = 20_000
        client.controlEncoding = "UTF-8"
        client.connect(conn.host, conn.port.takeIf { it > 0 } ?: 21)
        val user = conn.username.ifBlank { "anonymous" }
        val pass = if (conn.username.isBlank()) "dpplayer@local" else conn.password
        if (!client.login(user, pass)) {
            client.disconnect()
            throw IllegalStateException("FTP login failed for user '$user'")
        }
        client.enterLocalPassiveMode()
        client.setFileType(FTP.BINARY_FILE_TYPE)
        if (client is FTPSClient) {
            runCatching {
                client.execPBSZ(0)
                client.execPROT("P")
            }
        }
        return client
    }

    suspend fun listDirectory(
        conn: NetworkConnection,
        relativeDir: String = "",
    ): List<RemoteMediaNode> = withContext(Dispatchers.IO) {
        val basePath = listOf(conn.shareOrPath.trim('/'), relativeDir.trim('/'))
            .filter { it.isNotEmpty() }
            .joinToString("/")
        val targetPath = if (basePath.isEmpty()) "/" else "/$basePath"

        val client = openClient(conn)
        try {
            val files = client.listFiles(targetPath)
            val out = ArrayList<RemoteMediaNode>()
            for (f in files) {
                val name = f.name ?: continue
                if (name == "." || name == "..") continue
                val isDir = f.isDirectory
                if (!isDir && !MediaFileFilter.isPlayableMedia(name)) continue
                val childRel = if (relativeDir.trim('/').isEmpty()) name else "${relativeDir.trim('/')}/$name"
                val fullPath = if (targetPath == "/") "/$name" else "$targetPath/$name"
                out += RemoteMediaNode(
                    name = name,
                    path = childRel,
                    streamUrl = "ftp://${conn.host}:${conn.port}$fullPath",
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else f.size.coerceAtLeast(0L),
                    lastModifiedMs = f.timestamp?.timeInMillis ?: 0L,
                    mimeType = if (isDir) "" else MediaFileFilter.guessMimeType(name),
                )
            }
            out.sortedWith(compareByDescending<RemoteMediaNode> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        } finally {
            runCatching {
                if (client.isConnected) {
                    client.logout()
                    client.disconnect()
                }
            }
        }
    }

    fun getFileSize(conn: NetworkConnection, relativePath: String): Long {
        val fullPath = buildFullPath(conn, relativePath)
        val client = openClient(conn)
        return try {
            val sizeReply = client.getSize(fullPath)?.toLongOrNull()
            sizeReply ?: client.mlistFile(fullPath)?.size ?: client.listFiles(fullPath).firstOrNull()?.size ?: 0L
        } finally {
            runCatching {
                if (client.isConnected) {
                    client.logout()
                    client.disconnect()
                }
            }
        }
    }

    fun streamRange(
        conn: NetworkConnection,
        relativePath: String,
        startOffset: Long,
        endInclusive: Long,
        output: OutputStream,
    ) {
        val fullPath = buildFullPath(conn, relativePath)
        val client = openClient(conn)
        try {
            if (startOffset > 0L) {
                client.restartOffset = startOffset
            }
            val input = client.retrieveFileStream(fullPath)
                ?: throw IllegalStateException("FTP could not open stream for $fullPath")
            input.use { stream ->
                val buffer = ByteArray(64 * 1024)
                var remaining = if (endInclusive >= startOffset) (endInclusive - startOffset + 1L) else Long.MAX_VALUE
                while (remaining > 0L) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = stream.read(buffer, 0, toRead)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    remaining -= read
                }
                output.flush()
            }
            runCatching { client.completePendingCommand() }
        } finally {
            runCatching {
                if (client.isConnected) {
                    client.abort()
                    client.disconnect()
                }
            }
        }
    }

    private fun buildFullPath(conn: NetworkConnection, relativePath: String): String {
        val joined = listOf(conn.shareOrPath.trim('/'), relativePath.trim('/'))
            .filter { it.isNotEmpty() }
            .joinToString("/")
        return if (joined.isEmpty()) "/" else "/$joined"
    }
}
