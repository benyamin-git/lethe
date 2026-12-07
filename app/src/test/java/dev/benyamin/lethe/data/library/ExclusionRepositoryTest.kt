package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.data.trackRecord
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.util.Clock
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExclusionRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: TestStorage
    private lateinit var trackDao: FakeTrackDao
    private lateinit var exclusionDao: FakeExclusionDao
    private lateinit var repository: ExclusionRepository
    private var mirrorRequests = 0

    @Before
    fun setUp() {
        storage = TestStorage(temporaryFolder.newFolder("library"))
        trackDao = FakeTrackDao()
        exclusionDao = FakeExclusionDao()
        mirrorRequests = 0
        repository = ExclusionRepository(
            trackDao = trackDao,
            exclusionDao = exclusionDao,
            storage = storage,
            mirror = MirrorTrigger { mirrorRequests++ },
            clock = Clock { 1_234L },
        )
    }

    @Test
    fun excludeTrackDeletesTheFileAndKeepsTheServerCopy() = runBlocking {
        val file = writeFile("Artist/Album/song.flac")
        trackDao.upsert(syncedTrack(filePath = file.absolutePath))

        repository.excludeTrack("track-1")

        assertFalse(file.exists())
        assertEquals(listOf("track-1"), exclusionDao.exclusions.map { it.trackId })
        assertEquals("", trackDao.storedById.getValue("track-1").filePath)
        assertFalse(trackDao.storedById.getValue("track-1").dirty)
        assertEquals(1, mirrorRequests)
    }

    @Test
    fun excludeTrackLeavesAnUnsyncedCopyAlone() = runBlocking {
        val file = writeFile("Artist/Album/song.flac")
        trackDao.upsert(
            syncedTrack(filePath = file.absolutePath).copy(baseRevision = null),
        )

        repository.excludeTrack("track-1")

        assertTrue(file.exists())
        assertTrue(exclusionDao.exclusions.isEmpty())
        assertEquals(file.absolutePath, trackDao.storedById.getValue("track-1").filePath)
        assertEquals(0, mirrorRequests)
    }

    @Test
    fun excludeAlbumExpandsEveryTrack() = runBlocking {
        val first = writeFile("Artist/Album/one.flac")
        val second = writeFile("Artist/Album/two.flac")
        val firstTrack = syncedTrack(id = "track-1", filePath = first.absolutePath)
        val secondTrack = syncedTrack(id = "track-2", filePath = second.absolutePath)
            .copy(title = "Other")
        trackDao.upsert(firstTrack)
        trackDao.upsert(secondTrack)
        trackDao.albumTrackRecords = listOf(
            trackRecord(firstTrack),
            trackRecord(secondTrack),
        )

        repository.excludeAlbum("Artist|Album")

        assertEquals(setOf("track-1", "track-2"), exclusionDao.exclusions.map { it.trackId }.toSet())
        assertFalse(first.exists())
        assertFalse(second.exists())
        assertEquals("", trackDao.storedById.getValue("track-1").filePath)
        assertEquals("", trackDao.storedById.getValue("track-2").filePath)
    }

    @Test
    fun restoreTrackRemovesTheExclusionAndAsksForADownload() = runBlocking {
        exclusionDao.insert(
            ExclusionEntity("track-1", 1L),
        )

        repository.restoreTrack("track-1")

        assertTrue(exclusionDao.exclusions.isEmpty())
        assertEquals(1, mirrorRequests)
    }

    @Test
    fun restoreAllClearsTheExclusionList() = runBlocking {
        exclusionDao.insert(
            ExclusionEntity("track-1", 1L),
        )
        exclusionDao.insert(
            ExclusionEntity("track-2", 2L),
        )

        repository.restoreAll()

        assertTrue(exclusionDao.exclusions.isEmpty())
        assertEquals(1, mirrorRequests)
    }

    @Test
    fun observeAllJoinsLiveTracks() = runBlocking {
        val file = writeFile("Artist/Album/song.flac")
        val track = syncedTrack(filePath = file.absolutePath).copy(
            artworkHash = "art-1",
        )
        trackDao.upsert(track)
        repository.excludeTrack("track-1")

        val rows = repository.observeAll().first()

        assertEquals(1, rows.size)
        assertEquals("Song", rows.single().title)
        assertEquals("art-1", rows.single().artworkHash)
        assertEquals(1_234L, rows.single().createdAt)
    }

    private fun syncedTrack(
        id: String = "track-1",
        filePath: String,
    ) = trackEntity(
        id = id,
        filePath = filePath,
        album = "Album",
        albumArtist = "Artist",
    ).copy(baseRevision = 7L, dirty = false)

    private fun writeFile(relativePath: String): File =
        storage.fileFor(relativePath).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
}

private class TestStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}
