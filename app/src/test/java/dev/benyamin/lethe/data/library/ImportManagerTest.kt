package dev.benyamin.lethe.data.library

import android.net.Uri
import androidx.paging.PagingSource
import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.artwork.ArtworkProcessor
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.dao.AlbumSummaryRow
import dev.benyamin.lethe.data.db.dao.ArtistSummaryRow
import dev.benyamin.lethe.data.db.dao.GenreSummaryRow
import dev.benyamin.lethe.data.db.dao.SharedBulkFieldsRow
import dev.benyamin.lethe.data.db.dao.TrackRecord
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.sync.BlobUploader
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.TransferResult
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.data.tags.TrackTags
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import dev.benyamin.lethe.util.trackIdForSha256
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportManagerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: TestLibraryStorage
    private lateinit var trackDao: FakeTrackDao
    private val folderDao = FakeFolderDao()
    private var rescans = 0
    private lateinit var uploadQueue: UploadQueue
    private var syncRequests = 0

    private val clock = Clock { 1_000L }

    @Before
    fun setUp() {
        storage = TestLibraryStorage(temporaryFolder.newFolder("library"))
        trackDao = FakeTrackDao()
        rescans = 0
        syncRequests = 0
        uploadQueue = UploadQueue(
            trackDao = trackDao,
            exclusionDao = FakeExclusionDao(),
            storage = storage,
            uploader = BlobUploader { hash, _, _ -> TransferResult.Success(hash, 0) },
        )
    }

    @Test
    fun importsNestedFilesAndAppliesFallbacks() = runBlocking {
        val tree = FakeTree(
            files = listOf(
                "Album/01 - First.mp3" to "first file".toByteArray(),
                "Album/02 - Second.flac" to "second file".toByteArray(),
            ),
        )
        val tags = TrackTags(
            title = "Second",
            artist = "Artist",
            album = "Tag Album",
            albumArtist = null,
            year = "2026",
            track = "2/10",
            disc = "1",
            genre = "Rock",
            composer = "Composer",
            comment = "Comment",
            artwork = null,
            durationMs = 1_234,
            sampleRate = 44_100,
            channels = 2,
            bitRate = 320_000,
        )
        val manager = manager(
            TagReader { file -> tags.takeIf { file.extension == "flac" } },
        )
        val progress = mutableListOf<ImportProgress>()

        val result = manager.importTree(tree) { progress += it }

        assertEquals(2, result.imported)
        assertEquals(0, result.skipped)
        assertTrue(result.failed.isEmpty())
        assertEquals(2, trackDao.tracks.size)
        assertEquals(2, progress.last().copied)
        assertEquals(2, progress.last().total)

        val first = trackDao.tracks.values.first { it.title == "01 - First" }
        assertEquals("Unknown Artist", first.artist)
        assertEquals("Album", first.album)
        assertEquals("Unknown Artist", first.albumArtist)
        assertEquals("mp3", first.format)
        assertEquals("Root/Album/01 - First.mp3", first.relativePath)
        assertEquals(sha256("first file".toByteArray()), first.blobHash)
        assertEquals(trackIdForSha256(first.blobHash!!), first.id)
        assertEquals(1_000L, first.addedAt)
        assertTrue(first.dirty)
        assertTrue(File(first.filePath).isFile)

        val second = trackDao.tracks.values.first { it.title == "Second" }
        assertEquals("Artist", second.artist)
        assertEquals("Tag Album", second.album)
        assertEquals("Artist", second.albumArtist)
        assertEquals(2026, second.year)
        assertEquals(2, second.trackNo)
        assertEquals(1, second.discNo)
        assertEquals("Rock", second.genre)
        assertEquals("Composer", second.composer)
        assertEquals("Comment", second.comment)
        assertEquals(1_234L, second.durationMs)
        assertEquals(44_100, second.sampleRate)
        assertEquals(2, second.channels)
        assertEquals(320_000, second.bitRate)
        assertEquals("Root/Album/02 - Second.flac", second.relativePath)
        assertEquals(sha256("second file".toByteArray()), second.blobHash)
    }

    @Test
    fun enqueuesEveryNewBlobAndRequestsOneSync() = runBlocking {
        val tree = FakeTree(
            files = listOf(
                "a.mp3" to "a".toByteArray(),
                "b.mp3" to "b".toByteArray(),
            ),
        )

        manager(TagReader { null }).importTree(tree)

        val requests = uploadQueue.observe().first()
        assertEquals(2, requests.size)
        assertEquals(
            trackDao.tracks.values.map { it.blobHash }.toSet(),
            requests.map { it.hash }.toSet(),
        )
        assertEquals(1, syncRequests)
    }

    @Test
    fun skipsDuplicateHashes() = runBlocking {
        val bytes = "identical".toByteArray()
        val tree = FakeTree(
            files = listOf(
                "A/one.mp3" to bytes,
                "B/two.mp3" to bytes,
            ),
        )

        val result = manager(TagReader { null }).importTree(tree)

        assertEquals(1, result.imported)
        assertEquals(1, result.skipped)
        assertEquals(1, trackDao.tracks.size)
    }

    @Test
    fun storesArtworkContentAddressed() = runBlocking {
        val artwork = byteArrayOf(
            0x89.toByte(),
            0x50.toByte(),
            0x4E.toByte(),
            0x47.toByte(),
            0x0D.toByte(),
            0x0A.toByte(),
            0x1A.toByte(),
            0x0A.toByte(),
        )
        val tags = TrackTags(
            title = "Art",
            artist = "Artist",
            album = "Album",
            albumArtist = "Artist",
            year = "2026",
            track = "1",
            disc = "1",
            genre = null,
            composer = null,
            comment = null,
            artwork = artwork,
            durationMs = 600,
            sampleRate = 44_100,
            channels = 1,
            bitRate = 64_000,
        )
        val tree = FakeTree(files = listOf("Art/art.mp3" to "art file".toByteArray()))

        manager(TagReader { tags }).importTree(tree)

        val track = trackDao.tracks.values.single()
        val expectedHash = sha256(artwork)
        assertEquals(expectedHash, track.artworkHash)
        assertTrue(storage.artworkFile(expectedHash).isFile)
    }

    @Test
    fun ignoresUnsupportedFiles() = runBlocking {
        val tree = FakeTree(
            files = listOf(
                "cover.jpg" to "jpeg".toByteArray(),
                "notes.txt" to "text".toByteArray(),
                "song.mp3" to "audio".toByteArray(),
            ),
        )
        val progress = mutableListOf<ImportProgress>()

        val result = manager(TagReader { null }).importTree(tree) { progress += it }

        assertEquals(1, result.imported)
        assertEquals(1, trackDao.tracks.size)
        assertEquals(1, progress.last().total)
    }

    @Test
    fun enqueuesOneRescanAfterImport() = runBlocking {
        val tree = FakeTree(
            files = listOf(
                "A/one.mp3" to "one".toByteArray(),
                "A/two.mp3" to "two".toByteArray(),
            ),
        )

        manager(TagReader { null }).importTree(tree)

        assertEquals(1, rescans)
    }

    @Test
    fun recordsFailuresAndContinues() = runBlocking {
        val tree = object : SafDocumentTree {
            override val rootName = "Root"
            override val entries = listOf(
                SafEntry("broken", "broken.mp3", "broken.mp3", 1),
                SafEntry("good", "good.mp3", "good.mp3", 4),
            )

            override fun open(entry: SafEntry): InputStream {
                if (entry.documentUri == "broken") {
                    throw IOException("cannot read")
                }
                return "good".byteInputStream()
            }
        }

        val result = manager(TagReader { null }).importTree(tree)

        assertEquals(1, result.imported)
        assertEquals(1, result.failed.size)
        assertEquals("broken", result.failed.single().documentUri)
        assertEquals("cannot read", result.failed.single().reason)
        assertEquals("Root/good.mp3", trackDao.tracks.values.single().relativePath)
    }

    @Test
    fun importsSelectedFilesAsOneBatch() = runBlocking {
        val tree = FakeTree(
            rootName = "Imported",
            files = listOf(
                "first.mp3" to "first".toByteArray(),
                "second.flac" to "second".toByteArray(),
            ),
        )
        @Suppress("UNCHECKED_CAST")
        val uris = listOf(
            "content://docs/first",
            "content://docs/second",
        ) as List<Uri>
        var opened: List<Uri>? = null
        val manager = manager(
            TagReader { null },
            safImport = object : SafImport {
                override fun open(treeUri: Uri): SafDocumentTree = error("Not used")

                override fun openFiles(uris: List<Uri>): SafDocumentTree {
                    opened = uris
                    return tree
                }
            },
        )

        val result = manager.importFiles(uris)

        assertEquals(uris, opened)
        assertEquals(2, result.imported)
        assertEquals(0, result.skipped)
        assertTrue(result.failed.isEmpty())
        assertEquals(
            "Imported/first.mp3",
            trackDao.tracks.values.first { it.title == "first" }.relativePath,
        )
        assertEquals(1, syncRequests)
    }

    @Test
    fun sanitizesLibraryPaths() {
        assertEquals(
            "Root One/Album/01.mp3",
            LibraryPaths.libraryRelativePath("Root One", "Album/01.mp3"),
        )
        assertEquals(
            "Root_Music/Album/01.mp3",
            LibraryPaths.libraryRelativePath("Root/Music", "Album/01.mp3"),
        )
        assertEquals(
            "Root/etc/passwd",
            LibraryPaths.libraryRelativePath("Root", "../../etc/passwd"),
        )
    }

    private fun manager(
        tagReader: TagReader,
        safImport: SafImport = object : SafImport {
            override fun open(treeUri: Uri): SafDocumentTree =
                error("SAF is not used in these tests")

            override fun openFiles(uris: List<Uri>): SafDocumentTree =
                error("SAF is not used in these tests")
        },
    ) = ImportManager(
        storage = storage,
        artworkRepository = ArtworkRepository(storage, ArtworkProcessor()),
        tagReader = tagReader,
        trackDao = trackDao,
        clock = clock,
        safImport = safImport,
        folderIndexer = FolderIndexer(trackDao, folderDao),
        rescanScheduler = RescanScheduler { rescans++ },
        uploadQueue = uploadQueue,
        syncTrigger = SyncTrigger { _ -> syncRequests++ },
    )
}

private class TestLibraryStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}

private class FakeTree(
    override val rootName: String = "Root",
    files: List<Pair<String, ByteArray>>,
) : SafDocumentTree {

    private val contents = files.toMap()

    override val entries: List<SafEntry> = files.map { (path, bytes) ->
        SafEntry(
            documentUri = path,
            relativePath = path,
            displayName = path.substringAfterLast('/'),
            sizeBytes = bytes.size.toLong(),
        )
    }

    override fun open(entry: SafEntry): InputStream =
        contents.getValue(entry.relativePath).inputStream()
}

private class FakeTrackDao : TrackDao {

    val tracks = linkedMapOf<String, TrackEntity>()

    override fun observeById(id: String): Flow<TrackEntity?> = flowOf(tracks[id])

    override suspend fun getById(id: String): TrackEntity? = tracks[id]

    override fun observeDirty(): Flow<List<TrackEntity>> =
        flowOf(tracks.values.filter { it.dirty })

    override suspend fun getDirty(): List<TrackEntity> = tracks.values.filter { it.dirty }

    override fun observeAll(): Flow<List<TrackEntity>> = flowOf(tracks.values.toList())

    override fun observeRecentlyAdded(limit: Int): Flow<List<TrackRecord>> = flowOf(emptyList())

    override fun observeFavourites(): Flow<List<TrackRecord>> = flowOf(
        tracks.values
            .filter { track -> track.favourite && track.deletedAt == null }
            .sortedBy { track -> track.title.lowercase() }
            .map { track ->
                TrackRecord(
                    track = track,
                    isExcluded = false,
                    isMissing = track.filePath.isBlank(),
                )
            },
    )

    override fun observeFavouriteCount(): Flow<Int> = flowOf(
        tracks.values.count { track -> track.favourite && track.deletedAt == null },
    )

    override fun observeFavouriteIds(): Flow<List<String>> = flowOf(
        tracks.values
            .filter { track -> track.favourite && track.deletedAt == null }
            .map { track -> track.id },
    )

    override suspend fun setFavourite(id: String, favourite: Boolean, updatedAt: Long) {
        tracks[id]?.takeIf { track -> track.deletedAt == null }?.let { track ->
            tracks[id] = track.copy(
                favourite = favourite,
                updatedAt = updatedAt,
                dirty = true,
            )
        }
    }

    override fun observeCount(): Flow<Int> = flowOf(tracks.size)

    override fun observeLocalCount(): Flow<Int> = flowOf(
        tracks.values.count { track -> track.deletedAt == null && track.filePath.isNotBlank() },
    )

    override fun observeLibrarySize(): Flow<Long> =
        flowOf(tracks.values.sumOf { it.fileSize })

    override suspend fun getAnyByBlobHash(hash: String): TrackEntity? =
        tracks.values.firstOrNull { it.blobHash == hash }

    override suspend fun countLiveByBlobHash(hash: String): Int =
        tracks.values.count { track -> track.blobHash == hash && track.deletedAt == null }

    override suspend fun getPendingDownloads(): List<TrackEntity> =
        tracks.values.filter { track -> track.downloadHash != null && track.deletedAt == null }

    override suspend fun getByIds(ids: List<String>): List<TrackEntity> =
        ids.mapNotNull { tracks[it] }

    override suspend fun getSharedBulkFields(ids: List<String>): SharedBulkFieldsRow =
        SharedBulkFieldsRow(null, null, null, null, null, null)

    override suspend fun upsert(track: TrackEntity) {
        tracks[track.id] = track
    }

    override suspend fun upsertAll(tracks: List<TrackEntity>) {
        tracks.forEach { track -> this.tracks[track.id] = track }
    }

    override suspend fun getAnyById(id: String): TrackEntity? = tracks[id]

    override suspend fun markSynced(id: String, revision: Long, updatedAt: Long) {
        val track = tracks[id] ?: return
        if (track.updatedAt == updatedAt) tracks[id] = track.copy(baseRevision = revision, dirty = false)
    }

    override suspend fun applyRemoteDelete(id: String, deletedAt: Long, revision: Long) {
        tracks[id]?.let { track ->
            tracks[id] = track.copy(
                deletedAt = deletedAt,
                updatedAt = deletedAt,
                baseRevision = revision,
                dirty = false,
            )
        }
    }

    override suspend fun markDeleted(id: String, deletedAt: Long) {
        tracks[id]?.let { track ->
            this.tracks[id] = track.copy(deletedAt = deletedAt, updatedAt = deletedAt, dirty = true)
        }
    }

    override fun pagingSource(
        sort: Int,
        genre: String?,
        format: String?,
        availability: Int?,
    ): PagingSource<Int, TrackRecord> = error("Not used")

    override fun observeAlbumSummaries(): Flow<List<AlbumSummaryRow>> = flowOf(emptyList())

    override fun observeArtistSummaries(): Flow<List<ArtistSummaryRow>> = flowOf(emptyList())

    override fun observeGenreSummaries(): Flow<List<GenreSummaryRow>> = flowOf(emptyList())

    override fun observeAlbumTracks(key: String): Flow<List<TrackRecord>> = flowOf(emptyList())

    override fun observeArtistTracks(artist: String): Flow<List<TrackRecord>> = flowOf(emptyList())

    override fun observeArtistAlbums(artist: String): Flow<List<AlbumSummaryRow>> = flowOf(emptyList())

    override fun observeGenreTracks(genre: String): Flow<List<TrackRecord>> = flowOf(emptyList())

    override fun observeFolderTracks(folderPath: String): Flow<List<TrackRecord>> = flowOf(emptyList())

    override suspend fun getRelativePaths(): List<String> =
        tracks.values.map { it.relativePath }

    override suspend fun getIdsUnderFolder(folder: String): List<String> =
        tracks.values
            .filter { track ->
                track.deletedAt == null && track.relativePath.startsWith("$folder/")
            }
            .map { track -> track.id }

    override suspend fun deletePlaylistItems(ids: List<String>) = Unit
    override suspend fun deleteQueueItems(ids: List<String>) = Unit
    override suspend fun deleteExclusions(ids: List<String>) = Unit
    override suspend fun clearDeletedPlayerItem(ids: List<String>) = Unit
    override suspend fun deleteRows(ids: List<String>) {
        ids.forEach { id -> tracks.remove(id) }
    }
}
