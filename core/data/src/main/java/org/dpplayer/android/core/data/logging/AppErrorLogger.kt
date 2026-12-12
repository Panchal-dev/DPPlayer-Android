package org.dpplayer.android.core.data.logging

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Lightweight, zero-lag Crash & Error Diagnostic Logger for DP Player v3.0.
 *
 * Performance & size guarantees:
 *  - Records ONLY crashes, playback/decoder errors, file operation errors, and network/bug exceptions.
 *  - Never logs routine playback ticks or verbose UI events.
 *  - All non-fatal error writes run asynchronously on a single MIN_PRIORITY daemon thread (zero UI jank).
 *  - Uncaught fatal crashes flush synchronously right before process termination so stack traces are never lost.
 *  - Strict 256 KB file cap: automatically trims oldest entries down to 160 KB so storage never bloats.
 */
object AppErrorLogger {

    private const val LOG_DIR_NAME = "dp_logs"
    private const val LOG_FILE_NAME = "dp_error_crash_log.txt"
    private const val MAX_LOG_BYTES = 256 * 1024L
    private const val TRIM_TARGET_BYTES = 160 * 1024L

    private val lock = Any()
    private val writerExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "dp-error-logger").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    @Volatile
    private var logFile: File? = null

    @Volatile
    private var initialized: Boolean = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val dir = File(context.applicationContext.filesDir, LOG_DIR_NAME).apply { mkdirs() }
            logFile = File(dir, LOG_FILE_NAME)

            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    writeEntrySync(
                        level = "CRASH",
                        category = "UncaughtException[${thread.name}]",
                        message = throwable.message ?: throwable.javaClass.simpleName,
                        throwable = throwable,
                    )
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
            initialized = true
        }
    }

    fun logError(category: String, message: String, throwable: Throwable? = null) {
        if (logFile == null) return
        writerExecutor.execute {
            runCatching {
                writeEntrySync(
                    level = "ERROR",
                    category = category,
                    message = message,
                    throwable = throwable,
                )
            }
        }
    }

    fun logBug(category: String, message: String) {
        if (logFile == null) return
        writerExecutor.execute {
            runCatching {
                writeEntrySync(
                    level = "WARN",
                    category = category,
                    message = message,
                    throwable = null,
                )
            }
        }
    }

    fun getLogSizeBytes(): Long = synchronized(lock) {
        logFile?.takeIf { it.exists() }?.length() ?: 0L
    }

    fun clearLogs() {
        synchronized(lock) {
            runCatching { logFile?.delete() }
        }
    }

    fun buildExportReport(context: Context): String {
        val pkgInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionName = pkgInfo?.versionName ?: "3.0.0"
        val nowStr = timestampNow()

        val header = buildString {
            appendLine("============================================================")
            appendLine("DP Player Diagnostic Error & Crash Report")
            appendLine("Exported : $nowStr")
            appendLine("App      : DP Player v$versionName (${context.packageName})")
            appendLine("Device   : ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android  : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("ABIs     : ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine("============================================================")
            appendLine()
        }

        val body = synchronized(lock) {
            val f = logFile
            if (f == null || !f.exists() || f.length() == 0L) {
                "No crashes or errors have been recorded yet.\n"
            } else {
                runCatching { f.readText(Charsets.UTF_8) }.getOrElse { "Could not read log file: ${it.message}\n" }
            }
        }
        return header + body
    }

    private fun writeEntrySync(
        level: String,
        category: String,
        message: String,
        throwable: Throwable?,
    ) {
        val f = logFile ?: return
        val ts = timestampNow()
        val entry = buildString {
            append("[").append(ts).append("] [").append(level).append("] [").append(category).append("] ")
            appendLine(message)
            if (throwable != null) {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                appendLine(sw.toString().trimEnd())
            }
            appendLine("---")
        }

        synchronized(lock) {
            f.parentFile?.mkdirs()
            f.appendText(entry, Charsets.UTF_8)
            if (f.length() > MAX_LOG_BYTES) {
                trimFileLocked(f)
            }
        }
    }

    private fun trimFileLocked(file: File) {
        runCatching {
            val bytes = file.readBytes()
            if (bytes.size <= TRIM_TARGET_BYTES) return
            val keepStart = (bytes.size - TRIM_TARGET_BYTES.toInt()).coerceAtLeast(0)
            var cut = keepStart
            while (cut < bytes.size && bytes[cut] != '\n'.code.toByte()) cut++
            val sliceStart = if (cut + 1 < bytes.size) cut + 1 else keepStart
            file.writeBytes(bytes.copyOfRange(sliceStart, bytes.size))
        }
    }

    private fun timestampNow(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
}
