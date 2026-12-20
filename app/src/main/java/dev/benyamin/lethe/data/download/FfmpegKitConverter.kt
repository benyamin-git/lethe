package dev.benyamin.lethe.data.download

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSessionCompleteCallback
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.StatisticsCallback
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

@Singleton
class FfmpegKitConverter @Inject constructor() : AudioConverter {

    override suspend fun convert(
        input: File,
        format: DownloadFormat,
        durationMs: Long,
        workingDir: File,
        onProgress: (Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (!input.isFile) {
            throw DownloadFailureException(DownloadErrorKind.Conversion)
        }
        if (!workingDir.isDirectory && !workingDir.mkdirs()) {
            throw DownloadFailureException(DownloadErrorKind.Conversion)
        }
        val plan = conversionPlan(input, format)
        val output = File(workingDir, plan.fileName)
        if (output.exists()) {
            output.delete()
        }
        val arguments = arrayOf("-y", "-hide_banner", "-nostdin") +
            plan.arguments.toTypedArray() +
            output.absolutePath
        runFfmpeg(arguments, durationMs, onProgress)
        if (!output.isFile || output.length() <= 0L) {
            throw DownloadFailureException(DownloadErrorKind.Conversion)
        }
        output
    }

    private fun conversionPlan(input: File, format: DownloadFormat): ConversionPlan {
        val inputArguments = listOf("-i", input.absolutePath, "-vn")
        return when (format) {
            DownloadFormat.Mp3 -> ConversionPlan(
                fileName = "converted.mp3",
                arguments = inputArguments + listOf(
                    "-c:a",
                    "libmp3lame",
                    "-b:a",
                    "320k",
                ),
            )
            DownloadFormat.M4a -> ConversionPlan(
                fileName = "converted.m4a",
                arguments = inputArguments + listOf(
                    "-c:a",
                    "aac",
                    "-b:a",
                    "256k",
                    "-movflags",
                    "+faststart",
                ),
            )
            DownloadFormat.Opus -> ConversionPlan(
                fileName = "converted.opus",
                arguments = inputArguments + listOf(
                    "-c:a",
                    "libopus",
                    "-b:a",
                    "160k",
                ),
            )
            DownloadFormat.Original -> when (probeAudioCodec(input)) {
                "aac" -> ConversionPlan(
                    fileName = "converted.m4a",
                    arguments = inputArguments + listOf(
                        "-c:a",
                        "copy",
                        "-movflags",
                        "+faststart",
                    ),
                )
                "opus" -> ConversionPlan(
                    fileName = "converted.opus",
                    arguments = inputArguments + listOf("-c:a", "copy"),
                )
                else -> ConversionPlan(
                    fileName = "converted.opus",
                    arguments = inputArguments + listOf(
                        "-c:a",
                        "libopus",
                        "-b:a",
                        "160k",
                    ),
                )
            }
        }
    }

    private fun probeAudioCodec(input: File): String? = runCatching {
        val session = FFprobeKit.getMediaInformation(input.absolutePath)
        val stream = session.mediaInformation
            ?.streams
            ?.firstOrNull { stream ->
                stream.type?.equals("audio", ignoreCase = true) == true
            }
        stream?.codec?.lowercase()
    }.getOrNull()

    private suspend fun runFfmpeg(
        arguments: Array<String>,
        durationMs: Long,
        onProgress: (Int) -> Unit,
    ) {
        suspendCancellableCoroutine<Unit> { continuation ->
            val complete = FFmpegSessionCompleteCallback { session ->
                if (!continuation.isActive) {
                    return@FFmpegSessionCompleteCallback
                }
                val returnCode = session.returnCode
                if (returnCode != null && ReturnCode.isSuccess(returnCode)) {
                    onProgress(100)
                    continuation.resume(Unit)
                } else {
                    continuation.resumeWithException(
                        DownloadFailureException(DownloadErrorKind.Conversion),
                    )
                }
            }
            val statistics = StatisticsCallback { stats ->
                if (!continuation.isActive) {
                    return@StatisticsCallback
                }
                val progress = if (durationMs > 0) {
                    ((stats.time * 1_000.0 / durationMs) * 100.0)
                        .toInt()
                        .coerceIn(0, 100)
                } else {
                    0
                }
                onProgress(progress)
            }
            val session = FFmpegKit.executeWithArgumentsAsync(
                arguments,
                complete,
                null,
                statistics,
            )
            continuation.invokeOnCancellation {
                FFmpegKit.cancel(session.sessionId)
            }
        }
    }

    private data class ConversionPlan(
        val fileName: String,
        val arguments: List<String>,
    )
}
