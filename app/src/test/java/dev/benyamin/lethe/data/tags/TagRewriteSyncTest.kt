package dev.benyamin.lethe.data.tags

import dev.benyamin.lethe.data.FakeBlobTrashDao
import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakePlayEventDao
import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.BlobHasher
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.data.sync.BlobDownloader
import dev.benyamin.lethe.data.sync.BlobUploader
import dev.benyamin.lethe.data.sync.Change
import dev.benyamin.lethe.data.sync.DownloadQueue
import dev.benyamin.lethe.data.sync.EntityType
import dev.benyamin.lethe.data.sync.FakeConflictDao
import dev.benyamin.lethe.data.sync.FakeSyncApi
import dev.benyamin.lethe.data.sync.FakeSyncApiFactory
import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.sync.InMemoryPreferencesDataStore
import dev.benyamin.lethe.data.sync.MemoryTokenStore
import dev.benyamin.lethe.data.sync.MirrorGate
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.MutationBuilder
import dev.benyamin.lethe.data.sync.MutationResult
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.PullResponse
import dev.benyamin.lethe.data.sync.PushResponse
import dev.benyamin.lethe.data.sync.ServerConfig
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.data.sync.SyncApi
import dev.benyamin.lethe.data.sync.SyncEngine
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.SyncResult
import dev.benyamin.lethe.data.sync.FakeSyncStateDao
import dev.benyamin.lethe.data.sync.SyncStateRepository
import dev.benyamin.lethe.data.sync.TransferResult
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TagRewriteSyncTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private var now = 1_000L
    private val clock = Clock { now }

    private lateinit var trackDao: FakeTrackDao
    private lateinit var trash: FakeBlobTrashDao
    private lateinit var exclusions: FakeExclusionDao
    private lateinit var playlists: FakePlaylistDao
    private lateinit var events: FakePlayEventDao
    private lateinit var conflicts: FakeConflictDao
    private lateinit var storage: RewriteTestStorage
    private lateinit var uploads: UploadQueue
    private lateinit var mutations: MutationBuilder
    private lateinit var writer: TagWriter

    private val uploaded = mutableListOf<String>()
    private var output = "rewritten".toByteArray()

    @Before
    fun setUp() {
        trackDao = FakeTrackDao()
        trash = FakeBlobTrashDao()
        exclusions = FakeExclusionDao()
        playlists = FakePlaylistDao()
        events = FakePlayEventDao()
        conflicts = FakeConflictDao()
        storage = RewriteTestStorage(temporaryFolder.newFolder("library"))
        uploads = UploadQueue(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            uploader = BlobUploader { hash, _, _ ->
                uploaded += hash
                TransferResult.Success(hash, 1)
            },
        )
        mutations = MutationBuilder(
            trackDao = trackDao,
            playlistDao = playlists,
            playEventDao = events,
            conflictDao = conflicts,
            exclusionDao = exclusions,
            json = json,
        )
        writer = TagWriter(
            trackDao = trackDao,
            blobTrashDao = trash,
            storage = storage,
            blobHasher = BlobHasher(),
            clock = clock,
            fileWriter = TagFileWriter { file, _ ->
                file.writeBytes(output)
                true
            },
        )
    }

    @Test
    fun acceptedRewriteClearsThePendingTrashRow() = runBlocking {
        seedTrack("original".toByteArray())
        val result = writer.write(TRACK_ID) as TagWriteResult.Success

        val pending = trash.pending().single()
        assertEquals(result.newHash, trackDao.getById(TRACK_ID)?.blobHash)
        assertEquals(BlobTrashReason.TagRewrite, pending.reason)

        val engine = engine(appliedApi())
        assertEquals(SyncResult.Success(pulled = 0, pushed = 1), engine.sync())

        assertTrue(trash.pending().isEmpty())
        assertTrue(uploaded.contains(result.newHash))
        val stored = checkNotNull(trackDao.getById(TRACK_ID))
        assertFalse(stored.dirty)
        assertEquals(9L, stored.baseRevision)
    }

    @Test
    fun aFailedPushLeavesTheTrashRowPending() = runBlocking {
        seedTrack("original".toByteArray())
        writer.write(TRACK_ID)

        val engine = engine(
            FakeSyncApi(
                pushHandler = { batch ->
                    PushResponse(
                        batch.map { mutation ->
                            MutationResult(
                                mutationId = mutation.mutationId,
                                status = MutationStatus.Error,
                                error = "not now",
                            )
                        },
                    )
                },
            ),
        )

        assertTrue(engine.sync() is SyncResult.Partial)
        assertEquals(1, trash.pending().size)
        assertTrue(checkNotNull(trackDao.getById(TRACK_ID)).dirty)
    }

    @Test
    fun aRemoteRewriteKeepsTheOldFileUntilTheNewBlobIsVerified() = runBlocking {
        val old = seedTrack("old bytes".toByteArray())
        val newBytes = "new bytes!".toByteArray()
        val newHash = sha256(newBytes)
        val payload = mutations.trackPayload(old).copy(
            blobHash = newHash,
            fileSize = newBytes.size.toLong(),
        )

        val engine = engine(
            FakeSyncApi(
                pullHandler = { _, _ ->
                    PullResponse(
                        changes = listOf(
                            Change(
                                entityType = EntityType.Track,
                                entityId = TRACK_ID,
                                revision = 5,
                                track = payload,
                            ),
                        ),
                        nextCursor = 5,
                        hasMore = false,
                    )
                },
            ),
        )
        engine.sync()

        var local = checkNotNull(trackDao.getById(TRACK_ID))
        assertEquals(old.blobHash, local.blobHash)
        assertEquals(newHash, local.downloadHash)
        assertEquals("old bytes", storage.fileFor(local.relativePath).readText())

        var fail = true
        val mirror = MirrorManager(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            preflight = StoragePreflight(FreeSpace { 1_000_000_000 }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, destination, _ ->
                    if (fail) {
                        TransferResult.Failure(hash, SyncError.Network("offline"))
                    } else {
                        destination.parentFile?.mkdirs()
                        destination.writeBytes(newBytes)
                        TransferResult.Success(hash, newBytes.size.toLong())
                    }
                },
            ),
            gate = MirrorGate { true },
        )

        val plan = mirror.plan()
        assertEquals(newHash, plan.missing.single().hash)
        mirror.download(plan)

        assertEquals("old bytes", storage.fileFor(local.relativePath).readText())
        local = checkNotNull(trackDao.getById(TRACK_ID))
        assertEquals(old.blobHash, local.blobHash)
        assertEquals(newHash, local.downloadHash)

        fail = false
        mirror.download(mirror.plan())

        assertEquals("new bytes!", storage.fileFor(local.relativePath).readText())
        local = checkNotNull(trackDao.getById(TRACK_ID))
        assertEquals(newHash, local.blobHash)
        assertNull(local.downloadHash)
        assertEquals(old.filePath, local.filePath)
    }

    private fun appliedApi(): FakeSyncApi = FakeSyncApi(
        pushHandler = { batch ->
            PushResponse(
                batch.map { mutation ->
                    MutationResult(
                        mutationId = mutation.mutationId,
                        status = MutationStatus.Applied,
                        revision = 9,
                    )
                },
            )
        },
    )

    private suspend fun engine(api: SyncApi): SyncEngine {
        val dataStore = InMemoryPreferencesDataStore()
        val tokens = MemoryTokenStore("device-token")
        val configs = ServerConfigRepository(
            dataStore = dataStore,
            tokenStore = tokens,
            client = OkHttpClient(),
            json = json,
        )
        configs.save(
            ServerConfig(
                id = "server-1",
                name = "Home",
                urls = listOf("https://one.example"),
                deviceName = "Pixel",
            ),
            "device-token",
        )
        return SyncEngine(
            apiFactory = FakeSyncApiFactory { api },
            selector = ServerUrlSelector(configs, dataStore, clock),
            configRepository = configs,
            tokenStore = tokens,
            trackDao = trackDao,
            playlistDao = playlists,
            playEventDao = events,
            conflictDao = conflicts,
            blobTrashDao = trash,
            trackDeletion = TrackDeletion(
                trackDao = trackDao,
                playlistDao = playlists,
                blobTrashDao = trash,
                storage = storage,
                folderIndexer = FolderIndexer(trackDao, FakeFolderDao()),
                clock = clock,
            ),
            syncState = SyncStateRepository(FakeSyncStateDao(), clock),
            mutations = mutations,
            uploads = uploads,
            mirror = MirrorTrigger {},
            json = json,
            clock = clock,
        )
    }

    private fun seedTrack(bytes: ByteArray): TrackEntity {
        val file = storage.fileFor(RELATIVE_PATH).apply {
            parentFile?.mkdirs()
            writeBytes(bytes)
        }
        val track = trackEntity(id = TRACK_ID, filePath = file.absolutePath).copy(
            relativePath = RELATIVE_PATH,
            fileSize = file.length(),
            blobHash = sha256(file),
            updatedAt = 500,
            baseRevision = 4,
            dirty = false,
        )
        trackDao.storedById[track.id] = track
        return track
    }

    private class RewriteTestStorage(root: File) : LibraryStorage {

        override val musicDir: File = File(root, "music").apply { mkdirs() }
        override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

        override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

        override fun artworkFile(hash: String): File = File(artworkDir, hash)
    }

    private companion object {
        const val TRACK_ID = "track-1"
        const val RELATIVE_PATH = "Root/track-1.flac"
    }
}
