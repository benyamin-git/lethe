package dev.benyamin.lethe.data.logging

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.BuildConfig
import dev.benyamin.lethe.util.Clock
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DebugLogStoreTest {

    @Test
    fun exportWritesAReadableFileSharedThroughFileProvider() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DebugLogStore(context, Clock { 1_700_000_000_000L })

        store.log("test:export-marker")
        val export = store.export()

        assertTrue("export should exist", export.exists())
        val text = export.readText()
        assertTrue(text.contains("Version: ${BuildConfig.VERSION_NAME}"))
        assertTrue(text.contains("test:export-marker"))

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", export)
        val shared = context.contentResolver.openInputStream(uri)
            ?.bufferedReader()
            ?.use { reader -> reader.readText() }
        assertTrue("FileProvider content should be readable", shared?.contains("test:export-marker") == true)

        export.delete()
    }
}
