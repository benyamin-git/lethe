package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.artwork.ArtworkProcessor
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.artwork.ArtworkTestStorage
import dev.benyamin.lethe.data.tags.NativeTags
import dev.benyamin.lethe.data.tags.TagFileWriter
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryExporterTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: ArtworkTestStorage
    private lateinit var trackDao: FakeTrackDao
    private lateinit var repository: ArtworkRepository
    private val writtenTags = mutableListOf<NativeTags>()

    @Before
    fun setUp() {
        storage = ArtworkTestStorage(temporaryFolder.newFolder("library"))
        trackDao = FakeTrackDao()
        repository = ArtworkRepository(storage, ArtworkProcessor())
    }

    @Test
    fun bakesTagsAndPreservesFoldersWithCollisionSafeNames() = runBlocking {
        val artworkHash = repository.import(PNG_SIGNATURE)
        val first = audio("Root/Album/one.mp3", "one")
        val second = audio("Root/Other/two.flac", "two")
        val third = audio("Root/Album/three.mp3", "three")
        trackDao.storedById["one"] = track("one", "Song", first, artworkHash)
        trackDao.storedById["two"] = track("two", "Song", second, null)
        trackDao.storedById["three"] = track("three", "Song", third, null)
        val tree = RecordingTree()
        val progress = mutableListOf<Int>()

        val result = exporter().export(tree) { progress += it }

        assertEquals(3, result.exported)
        assertTrue(result.failed.isEmpty())
        assertEquals(listOf(1, 2, 3), progress)
        assertEquals(
            setOf(
                "Root/Album/Song.mp3",
                "Root/Other/Song.flac",
                "Root/Album/Song (2).mp3",
            ),
            tree.files.keys,
        )
        assertEquals("Song", writtenTags.first().title)
        assertEquals("Artist", writtenTags.first().artist)
        assertEquals("2026", writtenTags.first().year)
        assertArrayEquals(PNG_SIGNATURE, writtenTags.first().artwork)
        assertEquals("one", first.readText())
        assertEquals("two", second.readText())
        assertEquals("three", third.readText())
        assertFalse(
            storage.musicDir.parentFile!!.listFiles().orEmpty()
                .any { it.name.startsWith(".lethe-export") },
        )
    }

    @Test
    fun avoidsNamesAlreadyInTheTargetFolder() = runBlocking {
        val file = audio("Root/Album/song.mp3", "audio")
        trackDao.storedById["track"] = track("track", "Song", file, null)
        val tree = RecordingTree().apply {
            paths += "Root/Album/Song.mp3"
            paths += "Root/Album/Song (2).mp3"
        }

        exporter().export(tree)

        assertEquals(setOf("Root/Album/Song (3).mp3"), tree.files.keys)
    }

    @Test
    fun reportsMissingFilesAndFailedTagWrites() = runBlocking {
        val present = audio("Root/Album/present.mp3", "audio")
        trackDao.storedById["present"] = track("present", "Present", present, null)
        trackDao.storedById["missing"] =
            track("missing", "Gone", storage.fileFor("Root/missing.flac"), null)

        val result = exporter().export(RecordingTree())

        assertEquals(1, result.exported)
        assertEquals(1, result.failed.size)
        assertEquals("Root/missing.flac", result.failed.single().documentUri)
        assertEquals("File not found", result.failed.single().reason)

        val failing = LibraryExporter(
            storage = storage,
            trackDao = trackDao,
            artworkRepository = repository,
            tagWriter = TagFileWriter { _, _ -> false },
            safExport = SafExport { RecordingTree() },
        )
        trackDao.storedById.remove("missing")

        val failed = failing.export(RecordingTree())

        assertEquals(0, failed.exported)
        assertEquals(1, failed.failed.size)
        assertEquals("Tag write failed", failed.failed.single().reason)
    }

    private fun exporter() = LibraryExporter(
        storage = storage,
        trackDao = trackDao,
        artworkRepository = repository,
        tagWriter = TagFileWriter { _, tags ->
            writtenTags += tags
            true
        },
        safExport = SafExport { error("SAF is not used in these tests") },
    )

    private fun audio(relativePath: String, contents: String): File =
        storage.fileFor(relativePath).apply {
            parentFile?.mkdirs()
            writeText(contents)
        }

    private fun track(
        id: String,
        title: String,
        file: File,
        artworkHash: String?,
    ) = trackEntity(
        id = id,
        title = title,
        format = file.extension,
        filePath = file.absolutePath,
        artworkHash = artworkHash,
    ).copy(
        relativePath = file.relativeTo(storage.musicDir).invariantSeparatorsPath,
        blobHash = runCatching { sha256(file) }.getOrNull(),
        fileSize = file.length(),
    )

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A,
        )
    }
}

private class RecordingTree : SafExportTree {

    val paths = mutableSetOf<String>()
    val files = linkedMapOf<String, ByteArray>()

    override fun exists(relativePath: String): Boolean = relativePath in paths

    override fun write(relativePath: String, mimeType: String, source: File) {
        paths += relativePath
        files[relativePath] = source.readBytes()
    }
}
