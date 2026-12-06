package dev.benyamin.lethe.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryExporter
import dev.benyamin.lethe.data.library.LibraryScanner
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.SafExportTree
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.util.sha256
import dev.benyamin.lethe.util.trackIdForSha256
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ExportTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var storage: LibraryStorage

    @Inject
    lateinit var exporter: LibraryExporter

    @Inject
    lateinit var scanner: LibraryScanner

    @Inject
    lateinit var tagReader: TagReader

    private val context = InstrumentationRegistry.getInstrumentation().context
    private val exportRoot = File(
        InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
        "export-test",
    )
    private var addedTrackIds: List<String> = emptyList()

    @Before
    fun setUp() {
        hiltRule.inject()
        exportRoot.deleteRecursively()
        // Instrumented tests share the app database; start from a clean
        // library so the exporter only sees rows this test creates.
        runBlocking {
            database.trackDao().deleteTracks(
                database.trackDao().observeAll().first().map { track -> track.id },
            )
        }
        storage.fileFor(SOURCE_RELATIVE_PATH).delete()
        storage.fileFor(RESCAN_RELATIVE_PATH).delete()
    }

    @Test
    fun exportsTagsAndArtworkIntoFolders() = runBlocking {
        val cover = context.assets.open("audio/cover.png").use { it.readBytes() }
        val source = storage.fileFor(SOURCE_RELATIVE_PATH).apply { parentFile?.mkdirs() }
        context.assets.open("audio/sample.mp3").use { input ->
            source.outputStream().use { output -> input.copyTo(output) }
        }
        val originalHash = sha256(source)
        storage.artworkFile(ARTWORK_HASH).writeBytes(cover)
        database.trackDao().upsert(track(source))

        val result = exporter.export(FileSafExportTree(exportRoot))

        assertEquals(1, result.exported)
        assertTrue(result.failed.isEmpty())
        val exported = File(exportRoot, "ExportTest/Album/Exported Song.mp3")
        assertTrue(exported.isFile)
        val tags = checkNotNull(tagReader.read(exported))
        assertEquals("Exported Song", tags.title)
        assertEquals("Export Artist", tags.artist)
        assertEquals("Export Album", tags.album)
        assertEquals("Export Album Artist", tags.albumArtist)
        assertEquals("2026", tags.year)
        assertEquals("2", tags.track)
        assertEquals("1", tags.disc)
        assertEquals("Rock", tags.genre)
        assertEquals("Composer", tags.composer)
        assertEquals("Comment", tags.comment)
        assertArrayEquals(cover, tags.artwork)
        assertEquals(originalHash, sha256(source))
    }

    @Test
    fun rescanReportsAddedAndMissingCounts() = runBlocking {
        val source = storage.fileFor(RESCAN_RELATIVE_PATH).apply { parentFile?.mkdirs() }
        context.assets.open("audio/sample.flac").use { input ->
            source.outputStream().use { output -> input.copyTo(output) }
        }
        database.trackDao().upsert(
            seedTrack(
                id = MISSING_ID,
                title = "Gone",
                filePath = "",
                relativePath = "ExportRescan/gone.mp3",
            ),
        )

        val result = scanner.rescan()

        assertTrue(result.added >= 1)
        assertTrue(result.missing >= 1)
        val added = database.trackDao().getById(trackIdForSha256(sha256(source)))
        assertEquals(RESCAN_RELATIVE_PATH, added?.relativePath)
        addedTrackIds = database.trackDao().observeAll().first()
            .map { track -> track.id }
            .filterNot { id -> id == MISSING_ID }
        assertEquals("", database.trackDao().getById(MISSING_ID)?.filePath)
    }

    @After
    fun tearDown(): Unit = runBlocking {
        database.trackDao().deleteTracks(
            (ALL_IDS + addedTrackIds).distinct(),
        )
        storage.fileFor(SOURCE_RELATIVE_PATH).delete()
        storage.fileFor(RESCAN_RELATIVE_PATH).delete()
        storage.artworkFile(ARTWORK_HASH).delete()
        exportRoot.deleteRecursively()
    }

    private fun track(source: File): TrackEntity = seedTrack(
        id = ID,
        title = "Exported Song",
        filePath = source.absolutePath,
        relativePath = SOURCE_RELATIVE_PATH,
        artworkHash = ARTWORK_HASH,
        blobHash = sha256(source),
    ).copy(
        trackNo = 2,
        composer = "Composer",
        comment = "Comment",
        fileSize = source.length(),
    )

    private fun seedTrack(
        id: String,
        title: String,
        filePath: String,
        relativePath: String,
        artworkHash: String? = null,
        blobHash: String? = null,
    ): TrackEntity = TrackEntity(
        id = id,
        title = title,
        artist = "Export Artist",
        album = "Export Album",
        albumArtist = "Export Album Artist",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 1_000L,
        format = "mp3",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 320_000,
        relativePath = relativePath,
        filePath = filePath,
        fileSize = 1L,
        blobHash = blobHash,
        artworkHash = artworkHash,
        importedAt = 1_000L,
        addedAt = 1_000L,
        updatedAt = 1_000L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )

    private companion object {
        const val ID = "export-test-1"
        const val MISSING_ID = "export-test-missing"
        const val ARTWORK_HASH = "export-test-cover"
        const val SOURCE_RELATIVE_PATH = "ExportTest/Album/01 Source.mp3"
        const val RESCAN_RELATIVE_PATH = "ExportRescan/New/fresh.flac"
        val ALL_IDS = listOf(ID, MISSING_ID)
    }
}

private class FileSafExportTree(private val root: File) : SafExportTree {

    override fun exists(relativePath: String): Boolean = File(root, relativePath).exists()

    override fun write(relativePath: String, mimeType: String, source: File) {
        val target = File(root, relativePath)
        target.parentFile?.mkdirs()
        source.copyTo(target, overwrite = true)
    }
}
