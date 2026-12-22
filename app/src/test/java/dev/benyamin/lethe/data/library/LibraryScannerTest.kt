package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.artwork.ArtworkProcessor
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.artwork.ArtworkTestStorage
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import dev.benyamin.lethe.util.trackIdForSha256
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryScannerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: ArtworkTestStorage
    private lateinit var trackDao: FakeTrackDao
    private lateinit var exclusions: FakeExclusionDao
    private lateinit var scanner: LibraryScanner

    @Before
    fun setUp() {
        storage = ArtworkTestStorage(temporaryFolder.newFolder("library"))
        trackDao = FakeTrackDao()
        exclusions = FakeExclusionDao()
        scanner = LibraryScanner(
            storage = storage,
            trackDao = trackDao,
            tagReader = TagReader { null },
            artworkRepository = ArtworkRepository(storage, ArtworkProcessor()),
            blobHasher = BlobHasher(),
            folderIndexer = FolderIndexer(trackDao, FakeFolderDao()),
            exclusionDao = exclusions,
            clock = Clock { 2_000L },
        )
    }

    @Test
    fun flagsMissingFilesAndRestoresThemWhenTheyReturn() = runBlocking {
        val relativePath = "Root/Album/song.mp3"
        val file = storage.fileFor(relativePath).apply {
            parentFile?.mkdirs()
            writeBytes("first".toByteArray())
        }
        val hash = sha256(file)
        val track = trackEntity(
            id = trackIdForSha256(hash),
            format = "mp3",
            filePath = file.absolutePath,
        ).copy(
            relativePath = relativePath,
            blobHash = hash,
            fileSize = file.length(),
        )
        trackDao.storedById[track.id] = track

        assertEquals(RescanResult(added = 0, updated = 0, missing = 0), scanner.rescan())

        file.delete()
        val missing = scanner.rescan()
        assertEquals(1, missing.missing)
        assertEquals("", trackDao.storedById.getValue(track.id).filePath)

        file.writeBytes("first".toByteArray())
        val restored = scanner.rescan()
        assertEquals(1, restored.updated)
        assertEquals(0, restored.missing)
        assertEquals(file.absolutePath, trackDao.storedById.getValue(track.id).filePath)
    }

    @Test
    fun addsNewFilesAndSkipsIdenticalCopies() = runBlocking {
        val first = storage.fileFor("Root/New/fresh.mp3").apply {
            parentFile?.mkdirs()
            writeBytes("fresh".toByteArray())
        }

        val result = scanner.rescan()

        assertEquals(1, result.added)
        val hash = sha256(first)
        val track = trackDao.storedById.getValue(trackIdForSha256(hash))
        assertEquals("fresh", track.title)
        assertEquals("New", track.album)
        assertEquals("Unknown Artist", track.artist)
        assertEquals("Root/New/fresh.mp3", track.relativePath)
        assertEquals(hash, track.blobHash)

        storage.fileFor("Root/Copy/fresh.mp3").apply {
            parentFile?.mkdirs()
            writeBytes("fresh".toByteArray())
        }
        assertEquals(0, scanner.rescan().added)
        assertEquals(1, trackDao.storedById.size)
    }

    @Test
    fun excludedTracksAreNotCountedAsMissing() = runBlocking {
        val track = trackEntity(id = "excluded", filePath = "").copy(
            relativePath = "Root/excluded.mp3",
            blobHash = null,
        )
        trackDao.storedById[track.id] = track
        exclusions.insert(ExclusionEntity(trackId = track.id, createdAt = 1_000L))

        val result = scanner.rescan()

        assertEquals(0, result.missing)
    }

    @Test
    fun detectsChangedBytesWithoutChangingTheTrackId() = runBlocking {
        val relativePath = "Root/Album/song.mp3"
        val file = storage.fileFor(relativePath).apply {
            parentFile?.mkdirs()
            writeBytes("old".toByteArray())
        }
        val oldHash = sha256(file)
        val id = trackIdForSha256(oldHash)
        trackDao.storedById[id] = trackEntity(
            id = id,
            filePath = file.absolutePath,
        ).copy(
            relativePath = relativePath,
            blobHash = oldHash,
            fileSize = file.length(),
        )

        file.writeBytes("new bytes".toByteArray())
        val result = scanner.rescan()

        assertEquals(1, result.updated)
        val updated = trackDao.storedById.getValue(id)
        assertEquals(sha256(file), updated.blobHash)
        assertEquals(file.length(), updated.fileSize)
        assertTrue(updated.dirty)
    }
}
