package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.artwork.ArtworkProcessor
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.library.BlobHasher
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.data.sync.BlobUploader
import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.TransferResult
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.tags.NativeTags
import dev.benyamin.lethe.data.tags.TagFileWriter
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.data.tags.TrackTags
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import dev.benyamin.lethe.util.trackIdForSha256
import java.io.File
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadImporterTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: ImporterTestStorage
    private lateinit var trackDao: FakeTrackDao
    private lateinit var folderDao: FakeFolderDao
    private lateinit var uploadQueue: UploadQueue
    private lateinit var fileWriter: RecordingTagWriter
    private lateinit var thumbnailFetcher: FakeThumbnailFetcher
    private var tagReads = 0
    private var syncRequests = 0
    private var freeBytes = Long.MAX_VALUE
    private val clock = Clock { NOW }

    private val thumbnail = byteArrayOf(
        0x89.toByte(),
        0x50,
        0x4E,
        0x47,
        0x0D,
        0x0A,
        0x1A,
        0x0A,
        1,
        2,
        3,
    )

    @Before
    fun setUp() {
        storage = ImporterTestStorage(temporaryFolder.newFolder("library"))
        trackDao = FakeTrackDao()
        folderDao = FakeFolderDao()
        fileWriter = RecordingTagWriter()
        thumbnailFetcher = FakeThumbnailFetcher(thumbnail)
        syncRequests = 0
        tagReads = 0
        freeBytes = Long.MAX_VALUE
        uploadQueue = UploadQueue(
            trackDao = trackDao,
            exclusionDao = FakeExclusionDao(),
            storage = storage,
            uploader = BlobUploader { hash, _, _ -> TransferResult.Success(hash, 0) },
        )
    }

    @Test
    fun importsNewTrackWithMetadataArtworkTagsAndSync() = runBlocking {
        val bytes = "audio bytes".toByteArray()
        val source = sourceFile(bytes)
        val hash = sha256(bytes)
        val metadata = downloadTrackMetadata(
            kind = PreviewKind.Playlist,
            playlistTitle = "Road Trip",
            channel = "Channel",
            entryTitle = "Entry Title",
            entryArtist = null,
            playlistIndex = 3,
            uploadYear = 2024,
            youtubeId = YOUTUBE_ID,
        )
        val request = ImportRequest(
            youtubeId = YOUTUBE_ID,
            metadata = metadata,
            durationMs = 2_000L,
            format = DownloadFormat.Mp3,
            sourceFile = source,
            thumbnailUrl = THUMBNAIL_URL,
            embedTags = true,
            relativePath = "Downloads/Road Trip/03 - Entry Title.mp3",
        )

        val outcome = importer { tags(1999L) }.import(request)

        assertTrue(outcome is ImportOutcome.Imported)
        outcome as ImportOutcome.Imported
        assertEquals(trackIdForSha256(hash), outcome.trackId)
        assertEquals(hash, outcome.blobHash)
        assertEquals(sha256(thumbnail), outcome.artworkHash)
        assertTrue(fileWriter.calls.isNotEmpty())
        val writtenTags = fileWriter.calls.single().second
        assertEquals("Entry Title", writtenTags.title)
        assertEquals("Channel", writtenTags.artist)
        assertEquals("Road Trip", writtenTags.album)
        assertEquals("Channel", writtenTags.albumArtist)
        assertEquals("2024", writtenTags.year)
        assertEquals("3", writtenTags.track)
        assertNull(writtenTags.disc)
        assertNull(writtenTags.genre)
        assertEquals(thumbnail.toList(), writtenTags.artwork?.toList())
        assertEquals(THUMBNAIL_URL, thumbnailFetcher.requestedUrl)

        val track = trackDao.storedById.getValue(outcome.trackId)
        assertEquals("Entry Title", track.title)
        assertEquals("Channel", track.artist)
        assertEquals("Road Trip", track.album)
        assertEquals("Channel", track.albumArtist)
        assertEquals(2024, track.year)
        assertEquals(3, track.trackNo)
        assertNull(track.discNo)
        assertNull(track.genre)
        assertNull(track.composer)
        assertNull(track.comment)
        assertEquals(1_999L, track.durationMs)
        assertEquals("mp3", track.format)
        assertEquals(44_100, track.sampleRate)
        assertEquals(2, track.channels)
        assertEquals(320_000, track.bitRate)
        assertEquals("Downloads/Road Trip/03 - Entry Title.mp3", track.relativePath)
        assertEquals(storage.fileFor(track.relativePath).absolutePath, track.filePath)
        assertEquals(bytes.size.toLong(), track.fileSize)
        assertEquals(hash, track.blobHash)
        assertEquals(sha256(thumbnail), track.artworkHash)
        assertEquals(YOUTUBE_ID, track.youtubeId)
        assertEquals(NOW, track.importedAt)
        assertEquals(NOW, track.addedAt)
        assertEquals(NOW, track.updatedAt)
        assertTrue(track.dirty)
        assertNull(track.deletedAt)
        assertTrue(storage.fileFor(track.relativePath).isFile)
        assertFalse(source.exists())
        assertTrue(storage.artworkFile(sha256(thumbnail)).isFile)
        assertTrue(uploadQueue.observe().first().any { it.trackId == track.id })
        assertEquals(1, syncRequests)
    }

    @Test
    fun embedTagsOffSkipsWriterButKeepsLibraryMetadataAndArtwork() = runBlocking {
        val source = sourceFile("another audio".toByteArray())
        val metadata = downloadTrackMetadata(
            kind = PreviewKind.Video,
            playlistTitle = null,
            channel = "Channel",
            entryTitle = "Video Title",
            entryArtist = null,
            playlistIndex = null,
            uploadYear = null,
            youtubeId = YOUTUBE_ID,
        )
        val request = ImportRequest(
            youtubeId = YOUTUBE_ID,
            metadata = metadata,
            durationMs = 1_200L,
            format = DownloadFormat.M4a,
            sourceFile = source,
            thumbnailUrl = THUMBNAIL_URL,
            embedTags = false,
            relativePath = "Downloads/Channel/Video Title.m4a",
        )

        val outcome = importer { null }.import(request)

        assertTrue(outcome is ImportOutcome.Imported)
        assertTrue(fileWriter.calls.isEmpty())
        val track = trackDao.storedById.values.single()
        assertEquals("Video Title", track.title)
        assertEquals("Channel", track.album)
        assertEquals(1_200L, track.durationMs)
        assertEquals("m4a", track.format)
        assertEquals(sha256(thumbnail), track.artworkHash)
        assertEquals(YOUTUBE_ID, track.youtubeId)
        assertTrue(storage.artworkFile(sha256(thumbnail)).isFile)
    }

    @Test
    fun linksExistingTrackWithMissingYoutubeId() = runBlocking {
        val bytes = "same audio".toByteArray()
        val hash = sha256(bytes)
        val source = sourceFile(bytes)
        trackDao.upsert(
            trackEntity(id = "existing", filePath = storage.musicDir.absolutePath)
                .copy(
                    blobHash = hash,
                    youtubeId = null,
                    dirty = false,
                    updatedAt = 1L,
                ),
        )
        val request = baseRequest(source, embedTags = false)

        val outcome = importer { null }.import(request)

        assertEquals(
            ImportOutcome.LinkedExisting("existing", hash, null),
            outcome,
        )
        val track = trackDao.storedById.getValue("existing")
        assertEquals(YOUTUBE_ID, track.youtubeId)
        assertEquals(NOW, track.updatedAt)
        assertTrue(track.dirty)
        assertEquals(1, trackDao.tracksWith("existing"))
        assertEquals(1, syncRequests)
        assertTrue(uploadQueue.observe().first().any { it.trackId == "existing" })
        assertFalse(storage.artworkFile(sha256(thumbnail)).isFile)
        assertTrue(source.isFile)
    }

    @Test
    fun skipsDuplicateWhenExistingTrackHasAnotherYoutubeId() = runBlocking {
        val bytes = "same audio with id".toByteArray()
        val hash = sha256(bytes)
        val source = sourceFile(bytes)
        trackDao.upsert(
            trackEntity(id = "existing", filePath = storage.musicDir.absolutePath)
                .copy(
                    blobHash = hash,
                    youtubeId = "otherYoutubeId",
                    dirty = false,
                ),
        )
        val request = baseRequest(source, embedTags = false)

        val outcome = importer { null }.import(request)

        assertEquals(ImportOutcome.Duplicate("existing"), outcome)
        val track = trackDao.storedById.getValue("existing")
        assertEquals("otherYoutubeId", track.youtubeId)
        assertFalse(track.dirty)
        assertFalse(storage.artworkFile(sha256(thumbnail)).isFile)
        assertEquals(0, syncRequests)
        assertTrue(source.isFile)
    }

    @Test
    fun reimportAfterDeleteResurrectsTheLiveTrack() = runBlocking {
        val bytes = "deleted audio".toByteArray()
        val hash = sha256(bytes)
        val id = trackIdForSha256(hash)
        val source = sourceFile(bytes)
        trackDao.upsert(
            trackEntity(id = id, filePath = "")
                .copy(
                    blobHash = hash,
                    youtubeId = YOUTUBE_ID,
                    deletedAt = 1L,
                    dirty = true,
                    updatedAt = 1L,
                ),
        )
        val request = baseRequest(source, embedTags = false)

        val outcome = importer { null }.import(request)

        assertTrue(outcome is ImportOutcome.Imported)
        outcome as ImportOutcome.Imported
        assertEquals(id, outcome.trackId)
        val track = trackDao.storedById.getValue(id)
        assertNull(track.deletedAt)
        assertEquals(YOUTUBE_ID, track.youtubeId)
        assertEquals(hash, track.blobHash)
        assertTrue(track.dirty)
        assertTrue(storage.fileFor(track.relativePath).isFile)
        assertEquals(1, trackDao.storedById.size)
        assertEquals(1, syncRequests)
        assertTrue(uploadQueue.observe().first().any { it.trackId == id })
    }

    @Test
    fun concurrentImportsOfTheSameAudioDedupeToImportedAndLinkedExisting() = runBlocking {
        val bytes = "concurrent audio".toByteArray()
        val first = sourceFile(bytes)
        val second = sourceFile(bytes)
        trackDao.getAnyByBlobHashDelayMs = 100

        val outcomes = listOf(
            async { importer { null }.import(baseRequest(first, embedTags = false)) },
            async { importer { null }.import(baseRequest(second, embedTags = false)) },
        ).map { it.await() }

        assertEquals(1, outcomes.count { it is ImportOutcome.Imported })
        assertEquals(1, outcomes.count { it is ImportOutcome.LinkedExisting })
        val track = trackDao.storedById.values.single()
        assertEquals(trackIdForSha256(sha256(bytes)), track.id)
        assertTrue(storage.fileFor(track.relativePath).isFile)
        assertEquals(1, trackDao.storedById.size)
    }

    @Test
    fun collisionSafePathAddsHashSuffixAndKeepsExistingFile() = runBlocking {
        val bytes = "new audio".toByteArray()
        val hash = sha256(bytes)
        val source = sourceFile(bytes)
        val relativePath = "Downloads/Channel/Title.mp3"
        val existing = storage.fileFor(relativePath)
        existing.parentFile?.mkdirs()
        existing.writeBytes("other audio".toByteArray())
        val request = baseRequest(source, embedTags = false, relativePath = relativePath)

        val outcome = importer { null }.import(request)

        assertTrue(outcome is ImportOutcome.Imported)
        val track = trackDao.storedById.values.single()
        assertEquals(
            "Downloads/Channel/Title (${hash.take(8)}).mp3",
            track.relativePath,
        )
        assertEquals(storage.fileFor(track.relativePath).absolutePath, track.filePath)
        assertEquals("other audio", existing.readText())
        assertEquals("new audio", storage.fileFor(track.relativePath).readText())
    }

    @Test
    fun tagWriteFailureMapsToConversionError() = runBlocking {
        val source = sourceFile("tag failure".toByteArray())
        fileWriter.succeed = false
        val request = baseRequest(source, embedTags = true)

        try {
            importer { null }.import(request)
            fail("expected DownloadFailureException")
        } catch (error: DownloadFailureException) {
            assertEquals(DownloadErrorKind.Conversion, error.kind)
        }
        assertTrue(source.isFile)
        assertTrue(trackDao.storedById.isEmpty())
    }

    @Test
    fun tagWriteFailureWithLowStorageMapsToStorageError() = runBlocking {
        val source = sourceFile("tag storage failure".toByteArray())
        fileWriter.succeed = false
        freeBytes = 0L
        val request = baseRequest(source, embedTags = true)

        try {
            importer { null }.import(request)
            fail("expected DownloadFailureException")
        } catch (error: DownloadFailureException) {
            assertEquals(DownloadErrorKind.Storage, error.kind)
        }
        assertTrue(source.isFile)
        assertTrue(trackDao.storedById.isEmpty())
    }

    @Test
    fun thumbnailFailureStillImportsWithoutArtwork() = runBlocking {
        val source = sourceFile("no art".toByteArray())
        thumbnailFetcher.failure = IOException("offline")
        val request = baseRequest(source, embedTags = false)

        val outcome = importer { null }.import(request)

        assertTrue(outcome is ImportOutcome.Imported)
        val track = trackDao.storedById.values.single()
        assertNull(track.artworkHash)
    }

    @Test
    fun originalFormatUsesActualConvertedExtension() = runBlocking {
        val source = sourceFile("original audio".toByteArray())
        val request = baseRequest(
            source,
            embedTags = false,
            format = DownloadFormat.Original,
            relativePath = "Downloads/Channel/Title.m4a",
        )

        importer { null }.import(request)

        assertEquals("m4a", trackDao.storedById.values.single().format)
    }

    private fun baseRequest(
        source: File,
        embedTags: Boolean,
        format: DownloadFormat = DownloadFormat.Mp3,
        relativePath: String = "Downloads/Channel/Title.mp3",
    ) = ImportRequest(
        youtubeId = YOUTUBE_ID,
        metadata = downloadTrackMetadata(
            kind = PreviewKind.Video,
            playlistTitle = null,
            channel = "Channel",
            entryTitle = "Title",
            entryArtist = null,
            playlistIndex = null,
            uploadYear = 2024,
            youtubeId = YOUTUBE_ID,
        ),
        durationMs = 1_000L,
        format = format,
        sourceFile = source,
        thumbnailUrl = THUMBNAIL_URL,
        embedTags = embedTags,
        relativePath = relativePath,
    )

    private fun importer(tags: () -> TrackTags?): DownloadImporter = DownloadImporter(
        storage = storage,
        trackDao = trackDao,
        tagReader = TagReader { tagReads++; tags() },
        artworkRepository = ArtworkRepository(storage, ArtworkProcessor()),
        thumbnailFetcher = thumbnailFetcher,
        fileWriter = fileWriter,
        blobHasher = BlobHasher(),
        folderIndexer = FolderIndexer(trackDao, folderDao),
        uploadQueue = uploadQueue,
        syncTrigger = SyncTrigger { _ -> syncRequests++ },
        clock = clock,
        preflight = StoragePreflight(FreeSpace { freeBytes }),
    )

    private fun sourceFile(bytes: ByteArray): File =
        File(storage.downloadWorkDir, "source-${System.nanoTime()}.webm").apply {
            writeBytes(bytes)
        }

    private fun tags(durationMs: Long = 0L) = TrackTags(
        title = "Tagged",
        artist = "Channel",
        album = "Album",
        albumArtist = "Channel",
        year = "2024",
        track = "3",
        disc = null,
        genre = null,
        composer = null,
        comment = null,
        artwork = null,
        durationMs = durationMs,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 320_000,
    )

    private fun FakeTrackDao.tracksWith(id: String): Int =
        storedById.keys.count { it == id }

    private class FakeThumbnailFetcher(
        var bytes: ByteArray?,
    ) : ThumbnailFetcher {
        var requestedUrl: String? = null
        var failure: Exception? = null

        override suspend fun fetch(url: String): ByteArray? {
            requestedUrl = url
            failure?.let { throw it }
            return bytes
        }
    }

    private class RecordingTagWriter : TagFileWriter {
        var succeed = true
        val calls = mutableListOf<Pair<File, NativeTags>>()

        override fun write(file: File, tags: NativeTags): Boolean {
            calls += file to tags
            return succeed
        }
    }

    private class ImporterTestStorage(root: File) : LibraryStorage {
        override val musicDir: File = File(root, "music").apply { mkdirs() }
        override val artworkDir: File = File(root, "artwork").apply { mkdirs() }
        override val downloadWorkDir: File = File(root, "download-work").apply { mkdirs() }

        override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

        override fun artworkFile(hash: String): File = File(artworkDir, hash)
    }

    private companion object {
        const val NOW = 5_000L
        const val YOUTUBE_ID = "dQw4w9WgXcQ"
        const val THUMBNAIL_URL = "https://i.ytimg.com/vi/dQw4w9WgXcQ/default.jpg"
    }
}
