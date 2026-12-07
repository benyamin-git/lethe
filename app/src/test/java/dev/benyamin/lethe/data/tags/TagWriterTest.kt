package dev.benyamin.lethe.data.tags

import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.dao.BlobTrashDao
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.BlobHasher
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TagWriterTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var trackDao: FakeTrackDao
    private lateinit var trashDao: FakeBlobTrashDao
    private lateinit var storage: TagWriterTestStorage
    private lateinit var fileWriter: RecordingTagFileWriter
    private lateinit var writer: TagWriter

    @Before
    fun setUp() {
        trackDao = FakeTrackDao()
        trashDao = FakeBlobTrashDao()
        storage = TagWriterTestStorage(temporaryFolder.newFolder("library"))
        fileWriter = RecordingTagFileWriter()
        writer = TagWriter(
            trackDao = trackDao,
            blobTrashDao = trashDao,
            storage = storage,
            blobHasher = BlobHasher(),
            clock = Clock { NOW },
            fileWriter = fileWriter,
        )
    }

    @Test
    fun writeUpdatesTheRowAndQueuesTheOldBlobForTrash() = runBlocking {
        val file = seedFile("Root/song.ogg", "original")
        trackDao.storedById[TRACK_ID] = entity(relativePath = "Root/song.ogg", blobHash = "old-hash")
        fileWriter.output = "rewritten".toByteArray()

        val result = writer.write(TRACK_ID)

        val success = result as TagWriteResult.Success
        val expectedHash = sha256("rewritten".toByteArray())
        assertEquals(TRACK_ID, success.trackId)
        assertEquals(expectedHash, success.newHash)

        val updated = checkNotNull(trackDao.storedById[TRACK_ID])
        assertEquals(expectedHash, updated.blobHash)
        assertEquals(file.length(), updated.fileSize)
        assertEquals(NOW, updated.updatedAt)
        assertTrue(updated.dirty)

        val trashed = trashDao.inserted.single()
        assertEquals("old-hash", trashed.hash)
        assertEquals(BlobTrashReason.TagRewrite, trashed.reason)
        assertEquals(NOW, trashed.createdAt)
        assertFalse(trashed.published)
    }

    @Test
    fun aRewriteCancelsAPendingServerDownload() = runBlocking {
        seedFile("Root/song.ogg", "original")
        trackDao.storedById[TRACK_ID] = entity(
            relativePath = "Root/song.ogg",
            blobHash = "old-hash",
            downloadHash = "server-hash",
        )
        fileWriter.output = "rewritten".toByteArray()

        val result = writer.write(TRACK_ID)

        assertTrue(result is TagWriteResult.Success)
        assertNull(checkNotNull(trackDao.storedById[TRACK_ID]).downloadHash)
    }

    @Test
    fun writeSendsTheCurrentFieldsAndArtworkToTheFile() = runBlocking {
        seedFile("Root/song.flac", "original")
        val artwork = byteArrayOf(1, 2, 3, 4)
        storage.artworkFile("art-1").writeBytes(artwork)
        trackDao.storedById[TRACK_ID] = entity(
            relativePath = "Root/song.flac",
            blobHash = "old-hash",
            artworkHash = "art-1",
        )
        fileWriter.output = "rewritten".toByteArray()

        writer.write(TRACK_ID)

        val tags = checkNotNull(fileWriter.lastTags)
        assertEquals("Written Title", tags.title)
        assertEquals("Written Artist", tags.artist)
        assertEquals("Written Album", tags.album)
        assertEquals("Written Album Artist", tags.albumArtist)
        assertEquals("2026", tags.year)
        assertEquals("3", tags.track)
        assertEquals("1", tags.disc)
        assertEquals("Written Genre", tags.genre)
        assertEquals("Written Composer", tags.composer)
        assertEquals("Written Comment", tags.comment)
        assertEquals(artwork.toList(), tags.artwork?.toList())
    }

    @Test
    fun clearingArtworkSendsNoPicture() = runBlocking {
        seedFile("Root/song.mp3", "original")
        trackDao.storedById[TRACK_ID] = entity(
            relativePath = "Root/song.mp3",
            blobHash = "old-hash",
            artworkHash = null,
        )
        fileWriter.output = "rewritten".toByteArray()

        writer.write(TRACK_ID)

        assertNull(fileWriter.lastTags?.artwork)
    }

    @Test
    fun anUnchangedFileIsNotQueuedForTrash() = runBlocking {
        seedFile("Root/song.m4a", "same bytes")
        val originalHash = sha256("same bytes".toByteArray())
        trackDao.storedById[TRACK_ID] = entity(
            relativePath = "Root/song.m4a",
            blobHash = originalHash,
        )
        fileWriter.output = "same bytes".toByteArray()

        val result = writer.write(TRACK_ID) as TagWriteResult.Success

        assertEquals(originalHash, result.newHash)
        assertTrue(trashDao.inserted.isEmpty())
    }

    @Test
    fun missingTrackAndMissingFileFailWithoutWriting() = runBlocking {
        val missingTrack = writer.write("missing")
        assertTrue(missingTrack is TagWriteResult.Failure)
        assertNull(fileWriter.lastTags)

        trackDao.storedById[TRACK_ID] = entity(relativePath = "Root/absent.flac", blobHash = "old")
        val missingFile = writer.write(TRACK_ID)
        assertTrue(missingFile is TagWriteResult.Failure)
        assertNull(fileWriter.lastTags)
        assertEquals("old", trackDao.storedById[TRACK_ID]?.blobHash)
    }

    @Test
    fun aFailedNativeWriteLeavesTheRowUntouched() = runBlocking {
        seedFile("Root/song.wav", "original")
        trackDao.storedById[TRACK_ID] = entity(relativePath = "Root/song.wav", blobHash = "old")
        fileWriter.succeeds = false
        fileWriter.output = "rewritten".toByteArray()

        val result = writer.write(TRACK_ID)

        assertTrue(result is TagWriteResult.Failure)
        assertEquals("old", trackDao.storedById[TRACK_ID]?.blobHash)
        assertTrue(trashDao.inserted.isEmpty())
    }

    private fun seedFile(relativePath: String, contents: String): File =
        storage.fileFor(relativePath).apply {
            parentFile?.mkdirs()
            writeText(contents)
        }

    private fun entity(
        relativePath: String,
        blobHash: String,
        artworkHash: String? = null,
        downloadHash: String? = null,
    ) = TrackEntity(
        id = TRACK_ID,
        title = "Written Title",
        artist = "Written Artist",
        album = "Written Album",
        albumArtist = "Written Album Artist",
        year = 2026,
        trackNo = 3,
        discNo = 1,
        genre = "Written Genre",
        composer = "Written Composer",
        comment = "Written Comment",
        durationMs = 180_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = relativePath,
        filePath = "/music/$relativePath",
        fileSize = 8L,
        blobHash = blobHash,
        artworkHash = artworkHash,
        downloadHash = downloadHash,
        importedAt = 1_000L,
        addedAt = 1_000L,
        updatedAt = 1_000L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = false,
        deletedAt = null,
    )

    private companion object {
        const val TRACK_ID = "tag-writer-track"
        const val NOW = 42_000L
    }
}

private class RecordingTagFileWriter : TagFileWriter {
    var succeeds = true
    var output: ByteArray = byteArrayOf()
    var lastTags: NativeTags? = null

    override fun write(file: File, tags: NativeTags): Boolean {
        lastTags = tags
        if (!succeeds) {
            return false
        }
        file.writeBytes(output)
        return true
    }
}

private class FakeBlobTrashDao : BlobTrashDao {
    val inserted = mutableListOf<BlobTrashEntity>()

    override suspend fun pending(): List<BlobTrashEntity> =
        inserted.filter { !it.published }

    override suspend fun insert(trash: BlobTrashEntity) {
        inserted.removeAll { it.hash == trash.hash }
        inserted += trash
    }

    override suspend fun insertAll(trash: List<BlobTrashEntity>) {
        trash.forEach { insert(it) }
    }

    override suspend fun markPublished(hash: String) {
        val index = inserted.indexOfFirst { it.hash == hash }
        if (index >= 0) {
            inserted[index] = inserted[index].copy(published = true)
        }
    }

    override suspend fun delete(hash: String) {
        inserted.removeAll { it.hash == hash }
    }

    override suspend fun deleteAll() {
        inserted.clear()
    }
}

private class TagWriterTestStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}
