package dev.benyamin.lethe.download

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
                Triple(DownloadFormat.Mp3, "converted.mp3", "mp3"),
                Triple(DownloadFormat.M4a, "converted.m4a", "m4a"),
                Triple(DownloadFormat.Opus, "converted.opus", "opus"),
                Triple(DownloadFormat.Original, "converted.opus", "opus"),
            ).forEach { (format, expectedName, expectedExtension) ->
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
            }
        } finally {
            root.deleteRecursively()
        }
    }
}
