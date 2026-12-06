package dev.benyamin.lethe.tags

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.data.tags.NativeTags
import dev.benyamin.lethe.data.tags.TagLibBridge
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TagLibBridgeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val testAssets = instrumentation.context.assets

    @Test
    fun roundTripsEveryFixtureFormat() {
        val artwork = testAssets.open("audio/cover.png").use { it.readBytes() }
        val tags = NativeTags(
            title = "Tïtle — 音楽",
            artist = "Artist",
            album = "Album",
            albumArtist = "Album Artist",
            year = "2026",
            track = "3",
            disc = "1",
            genre = "Electronic",
            composer = "Composer",
            comment = "Comment",
            artwork = artwork,
        )

        listOf("mp3", "flac", "m4a", "ogg", "opus", "wav").forEach { format ->
            val fixture = copyFixture(format)

            assertTrue(
                "write failed for $format",
                TagLibBridge.write(fixture.absolutePath, tags),
            )

            val read = TagLibBridge.read(fixture.absolutePath)
                ?: error("read returned null for $format")

            assertEquals("title for $format", tags.title, read.title)
            assertEquals("artist for $format", tags.artist, read.artist)
            assertEquals("album for $format", tags.album, read.album)
            assertEquals("album artist for $format", tags.albumArtist, read.albumArtist)
            assertEquals("year for $format", tags.year, read.year)
            assertEquals("track for $format", tags.track, read.track)
            assertEquals("disc for $format", tags.disc, read.disc)
            assertEquals("genre for $format", tags.genre, read.genre)
            assertEquals("composer for $format", tags.composer, read.composer)
            assertEquals("comment for $format", tags.comment, read.comment)
            assertTrue("duration for $format", read.durationMs > 0)
            assertTrue("sample rate for $format", read.sampleRate > 0)
            assertEquals("channels for $format", 1, read.channels)
            assertTrue("bit rate for $format", read.bitRate > 0)
            assertArrayEquals("artwork for $format", tags.artwork, read.artwork)

            assertTrue(
                "clear failed for $format",
                TagLibBridge.write(fixture.absolutePath, tags.copy(artwork = null)),
            )
            assertNull(
                "artwork was not cleared for $format",
                TagLibBridge.read(fixture.absolutePath)?.artwork,
            )
        }
    }

    private fun copyFixture(format: String): File {
        val directory = File(context.cacheDir, "taglib-fixtures").apply { mkdirs() }
        val target = File(directory, "sample.$format")
        testAssets.open("audio/sample.$format").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }
}
