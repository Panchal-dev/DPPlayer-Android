package org.dpplayer.android.core.network.proxy

import android.util.Log
import org.dpplayer.android.core.model.NetworkConnection
import org.dpplayer.android.core.model.NetworkProtocol
import org.dpplayer.android.core.network.ftp.FtpBrowserClient
import org.dpplayer.android.core.network.smb.SmbBrowserClient
import org.dpplayer.android.core.network.util.MediaFileFilter
import org.dpplayer.android.core.network.webdav.WebDavBrowserClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight local loopback HTTP/1.1 Range streaming proxy (127.0.0.1).
 * Bridges SMB2/3, FTP/FTPS, and authenticated WebDAV files to Media3 ExoPlayer
 * with full HTTP 206 Partial Content seeking and zero credentials leaked into MediaItem URIs.
 */
class LanStreamProxy(
    private val smbClient: SmbBrowserClient,
    private val ftpClient: FtpBrowserClient,
    private val webDavClient: WebDavBrowserClient,
) {
    private data class StreamTarget(
        val connection: NetworkConnection,
        val remotePath: String,
        val fileName: String,
        val knownSizeBytes: Long,
        val mimeType: String,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokens = ConcurrentHashMap<String, StreamTarget>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var boundPort: Int = -1

    @Synchronized
    private fun ensureStarted(): Int {
        if (serverSocket != null && boundPort > 0) return boundPort
        val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        serverSocket = ss
        boundPort = ss.localPort
        scope.launch { acceptLoop(ss) }
        Log.i(TAG, "LanStreamProxy started on 127.0.0.1:$boundPort")
        return boundPort
    }

    /**
     * Registers a remote SMB/FTP/WebDAV file and returns a seekable local loopback HTTP URL
     * ready to pass straight to Media3 ExoPlayer.
     */
    fun registerStream(
        connection: NetworkConnection,
        remotePath: String,
        fileName: String,
        knownSizeBytes: Long = 0L,
    ): String {
        val port = ensureStarted()
        val token = UUID.randomUUID().toString().replace("-", "")
        if (tokens.size > 64) {
            tokens.keys.take(32).forEach { tokens.remove(it) }
        }
        tokens[token] = StreamTarget(
            connection = connection,
            remotePath = remotePath,
            fileName = fileName,
            knownSizeBytes = knownSizeBytes,
            mimeType = MediaFileFilter.guessMimeType(fileName),
        )
        return "http://127.0.0.1:$port/lan/$token"
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        boundPort = -1
        tokens.clear()
    }

    private suspend fun acceptLoop(ss: ServerSocket) {
        while (scope.isActive && !ss.isClosed) {
            val client = try {
                ss.accept()
            } catch (_: Throwable) {
                break
            }
            scope.launch { handleClient(client) }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 30_000
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val reqPath = parts[1].substringBefore('?')

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                val out = s.getOutputStream()
                val token = reqPath.removePrefix("/lan/").trim('/')
                val target = tokens[token]
                if (target == null) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                val totalLength = if (target.knownSizeBytes > 0L) target.knownSizeBytes else resolveSize(target)
                val range = MediaFileFilter.parseRangeHeader(rangeHeader, totalLength)
                val contentLength = if (totalLength > 0L) (range.endInclusive - range.start + 1L) else -1L

                val status = if (range.isPartial && totalLength > 0L) "206 Partial Content" else "200 OK"
                val headers = buildString {
                    append("HTTP/1.1 ").append(status).append("\r\n")
                    append("Content-Type: ").append(target.mimeType).append("\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    if (contentLength >= 0L) {
                        append("Content-Length: ").append(contentLength).append("\r\n")
                    }
                    if (range.isPartial && totalLength > 0L) {
                        append("Content-Range: bytes ")
                            .append(range.start).append('-')
                            .append(range.endInclusive).append('/')
                            .append(totalLength).append("\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray())
                out.flush()

                if (method == "HEAD") return

                when (target.connection.protocol) {
                    NetworkProtocol.SMB -> smbClient.streamRange(
                        target.connection, target.remotePath, range.start, range.endInclusive, out
                    )
                    NetworkProtocol.FTP -> ftpClient.streamRange(
                        target.connection, target.remotePath, range.start, range.endInclusive, out
                    )
                    NetworkProtocol.WEBDAV -> webDavClient.streamRange(
                        target.connection, target.remotePath, range.start, range.endInclusive, out
                    )
                }
            }.onFailure { err ->
                Log.d(TAG, "LanStreamProxy client closed/failed: ${err.message}")
            }
        }
    }

    private fun resolveSize(target: StreamTarget): Long = runCatching {
        when (target.connection.protocol) {
            NetworkProtocol.SMB -> smbClient.getFileSize(target.connection, target.remotePath)
            NetworkProtocol.FTP -> ftpClient.getFileSize(target.connection, target.remotePath)
            NetworkProtocol.WEBDAV -> webDavClient.getFileSize(target.connection, target.remotePath)
        }
    }.getOrDefault(0L)

    companion object {
        private const val TAG = "DPPlayer"
    }
}
