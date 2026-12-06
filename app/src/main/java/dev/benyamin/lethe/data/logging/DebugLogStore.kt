package dev.benyamin.lethe.data.logging

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.benyamin.lethe.BuildConfig
import dev.benyamin.lethe.util.Clock
import java.io.File
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local, opt-in debug log. Nothing here leaves the device unless the user picks
 * "Export debug logs" in Settings. Callers must never pass tokens, request
 * bodies or full file paths.
 */
@Singleton
class DebugLogStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
) {

    private val lock = Any()

    fun log(message: String) {
        synchronized(lock) {
            val file = logFile()
            file.parentFile?.mkdirs()
            if (file.length() >= MAX_BYTES) {
                rotate(file)
            }
            file.appendText("${Instant.ofEpochMilli(clock.now())} $message\n")
        }
    }

    fun export(): File {
        val directory = File(context.cacheDir, CACHE_DIRECTORY)
        directory.mkdirs()
        val export = File(directory, "lethe-debug-${clock.now()}.txt")

        synchronized(lock) {
            export.bufferedWriter().use { writer ->
                writer.appendLine("Lethe debug logs")
                writer.appendLine("Version: ${BuildConfig.VERSION_NAME}")
                writer.appendLine()
                val file = logFile()
                if (file.exists()) {
                    file.forEachLine { line -> writer.appendLine(line) }
                }
            }
        }

        return export
    }

    private fun rotate(file: File) {
        val backup = File(file.parentFile, "$LOG_FILE.1")
        backup.delete()
        if (!file.renameTo(backup)) {
            file.delete()
        }
    }

    private fun logFile(): File = File(File(context.filesDir, LOG_DIRECTORY), LOG_FILE)

    private companion object {
        const val LOG_DIRECTORY = "logs"
        const val LOG_FILE = "lethe.log"
        const val CACHE_DIRECTORY = "logs"
        const val MAX_BYTES = 1L * 1024 * 1024
    }
}
