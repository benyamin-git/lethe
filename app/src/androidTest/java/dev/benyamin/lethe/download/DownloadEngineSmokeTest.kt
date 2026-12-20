package dev.benyamin.lethe.download

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadEngineSmokeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun startPython() {
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(context))
        }
    }

    @Test
    fun pinnedPythonPackagesReportExpectedVersions() {
        val versions = Json.parseToJsonElement(
            Python.getInstance()
                .getModule("lethe_downloader")
                .callAttr("runtime_versions")
                .toString(),
        ).jsonObject
        assertEquals("2026.12.12", versions.getValue("yt_dlp").jsonPrimitive.content)
        assertEquals("0.9.0", versions.getValue("yt_dlp_ejs").jsonPrimitive.content)
        assertTrue(versions.getValue("python").jsonPrimitive.content.startsWith("3.13"))
    }

    @Test
    fun pinnedPythonDependenciesImport() {
        val python = Python.getInstance()
        listOf("brotli", "certifi", "Cryptodome", "requests", "urllib3", "websockets")
            .forEach { module -> python.getModule(module) }
    }

    @Test
    fun quickJsExecutesJavaScript() {
        val qjs = File(context.applicationInfo.nativeLibraryDir, "libqjs.so")
        assertTrue("libqjs.so is missing at ${qjs.absolutePath}", qjs.isFile)
        val process = ProcessBuilder(qjs.absolutePath, "-e", "print(1+1)")
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertTrue("qjs timed out", process.waitFor(30, TimeUnit.SECONDS))
        assertEquals("2", output.trim())
        assertEquals(0, process.exitValue())
    }

    @Test
    fun ffmpegKitLoads() {
        val session = FFmpegKit.execute("-version")
        assertTrue(
            "FFmpegKit failed: ${session.failStackTrace.orEmpty()}",
            ReturnCode.isSuccess(session.returnCode),
        )
    }
}
