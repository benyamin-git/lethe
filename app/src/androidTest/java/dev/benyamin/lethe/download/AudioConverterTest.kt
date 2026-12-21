package dev.benyamin.lethe.download

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFprobeKit
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.FfmpegKitConverter
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioConverterTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun convertsWavToMp3M4aOpusAndOriginalFallback() = runBlocking {
        val root = File(context.cacheDir, "ffmpeg-converter-test").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val source = File(root, "sample.wav")
            instrumentation.context.assets.open("audio/sample.wav").use { input ->
                source.outputStream().use { output -> input.copyTo(output) }
            }
            val converter = FfmpegKitConverter()
            listOf(
                Quad(DownloadFormat.Mp3, "converted.mp3", "mp3", "mp3"),
                Quad(DownloadFormat.M4a, "converted.m4a", "m4a", "aac"),
                Quad(DownloadFormat.Opus, "converted.opus", "opus", "opus"),
                Quad(DownloadFormat.Original, "converted.opus", "opus", "opus"),
            ).forEach { (format, expectedName, expectedExtension, expectedCodec) ->
                val workDir = File(root, format.wireName).apply { mkdirs() }
                val updates = AtomicInteger(0)
                val output = converter.convert(
                    input = source,
                    format = format,
                    durationMs = 1_000L,
                    workingDir = workDir,
                    onProgress = { updates.incrementAndGet() },
                )

                assertEquals(format.wireName, expectedName, output.name)
                assertEquals(format.wireName, expectedExtension, output.extension)
                assertTrue("${format.wireName} output missing", output.isFile)
                assertTrue("${format.wireName} output empty", output.length() > 0L)
                assertTrue("${format.wireName} reported no progress", updates.get() > 0)
                assertEquals(format.wireName, expectedCodec, audioCodec(output))
            }

            val originalAac = copyAsset("audio/sample.m4a", File(root, "original.m4a"))
            val remuxedAac = converter.convert(
                input = originalAac,
                format = DownloadFormat.Original,
                durationMs = 1_000L,
                workingDir = File(root, "original-aac").apply { mkdirs() },
                onProgress = {},
            )
            assertEquals("converted.m4a", remuxedAac.name)
            assertEquals("aac", audioCodec(remuxedAac))

            val originalOpus = copyAsset("audio/sample.opus", File(root, "original.opus"))
            val remuxedOpus = converter.convert(
                input = originalOpus,
                format = DownloadFormat.Original,
                durationMs = 1_000L,
                workingDir = File(root, "original-opus").apply { mkdirs() },
                onProgress = {},
            )
            assertEquals("converted.opus", remuxedOpus.name)
            assertEquals("opus", audioCodec(remuxedOpus))
        } finally {
            root.deleteRecursively()
        }
    }

    private fun copyAsset(name: String, target: File): File {
        target.parentFile?.mkdirs()
        instrumentation.context.assets.open(name).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private fun audioCodec(file: File): String? =
        FFprobeKit.getMediaInformation(file.absolutePath)
            .mediaInformation
            ?.streams
            ?.firstOrNull { stream -> stream.type?.equals("audio", ignoreCase = true) == true }
            ?.codec

    private data class Quad(
        val format: DownloadFormat,
        val name: String,
        val extension: String,
        val codec: String,
    )
}
