package dev.benyamin.lethe.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.DeleteManager
import dev.benyamin.lethe.data.library.DeleteResult
import dev.benyamin.lethe.data.library.DeleteScope
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.RestoreResult
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.data.sync.BlobDownloader
import dev.benyamin.lethe.data.sync.BlobTransferClient
import dev.benyamin.lethe.data.sync.BlobUploader
import dev.benyamin.lethe.data.sync.Change
import dev.benyamin.lethe.data.sync.DownloadQueue
import dev.benyamin.lethe.data.sync.EntityType
import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.sync.HttpSyncApiFactory
import dev.benyamin.lethe.data.sync.MirrorGate
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.Mutation
import dev.benyamin.lethe.data.sync.MutationBuilder
import dev.benyamin.lethe.data.sync.MutationOp
import dev.benyamin.lethe.data.sync.MutationPusher
import dev.benyamin.lethe.data.sync.MutationResult
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.PlayEventPayload
import dev.benyamin.lethe.data.sync.PlaylistPayload
import dev.benyamin.lethe.data.sync.PullResponse
import dev.benyamin.lethe.data.sync.PushRequest
import dev.benyamin.lethe.data.sync.PushResponse
import dev.benyamin.lethe.data.sync.ServerConfig
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.data.sync.SyncEngine
import dev.benyamin.lethe.data.sync.SyncResult
import dev.benyamin.lethe.data.sync.SyncStateRepository
import dev.benyamin.lethe.data.sync.TokenStore
import dev.benyamin.lethe.data.sync.TrackPayload
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.sync.wireName
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeleteSyncTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var fake: DeleteServer
    private lateinit var databaseA: LetheDatabase
    private lateinit var databaseB: LetheDatabase
    private lateinit var storageA: DeleteStorage
    private lateinit var storageB: DeleteStorage
    private lateinit var engineA: SyncEngine
    private lateinit var engineB: SyncEngine
    private lateinit var uploadsA: UploadQueue
    private lateinit var transfersB: BlobTransferClient
    private lateinit var managerA: DeleteManager

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private var now = 1_700_000_000_000L
    private val clock = Clock { now }

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        databaseA = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        databaseB = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        storageA = DeleteStorage(File(context.cacheDir, "delete-a").apply { deleteRecursively() })
        storageB = DeleteStorage(File(context.cacheDir, "delete-b").apply { deleteRecursively() })

        fake = DeleteServer(json)
        server = MockWebServer()
        server.dispatcher = dispatcher()
        server.start()

        val url = server.url("/").toString().trimEnd('/')
        val transfersA = transfers(databaseA, url)
        transfersB = transfers(databaseB, url)
        uploadsA = uploads(databaseA, storageA, transfersA)
        val uploadsB = uploads(databaseB, storageB, transfersB)
        engineA = engine(databaseA, url, uploadsA, storageA)
        engineB = engine(databaseB, url, uploadsB, storageB)
        managerA = DeleteManager(
            trackDao = databaseA.trackDao(),
            playlistDao = databaseA.playlistDao(),
            exclusions = ExclusionRepository(
                trackDao = databaseA.trackDao(),
                exclusionDao = databaseA.exclusionDao(),
                storage = storageA,
                mirror = MirrorTrigger {},
                clock = clock,
            ),
            deletion = TrackDeletion(
                trackDao = databaseA.trackDao(),
                playlistDao = databaseA.playlistDao(),
                blobTrashDao = databaseA.blobTrashDao(),
                storage = storageA,
                folderIndexer = FolderIndexer(databaseA.trackDao(), databaseA.folderDao()),
                clock = clock,
            ),
            pusher = MutationPusher { mutations -> engineA.push(mutations) },
            mirror = MirrorTrigger {},
            clock = clock,
        )
    }

    @After
    fun tearDown() {
        server.close()
        databaseA.close()
        databaseB.close()
        storageA.musicDir.parentFile?.deleteRecursively()
        storageB.musicDir.parentFile?.deleteRecursively()
    }

    @Test
    fun deletingEverywhereRemovesTheFileOnBothDevicesAndRestoreBringsItBack() = runBlocking {
        val bytes = "lethe audio bytes".toByteArray()
        val fileA = storageA.fileFor(RELATIVE_PATH).apply {
            parentFile?.mkdirs()
            writeBytes(bytes)
        }
        val hash = sha256(fileA)
        fake.blobs[hash] = bytes
        databaseA.trackDao().upsert(
            TrackEntity(
                id = TRACK_ID,
                title = "Doomed",
                artist = "Artist",
                album = "Album",
                albumArtist = "Artist",
                year = 2026,
                trackNo = 1,
                discNo = 1,
                genre = "Rock",
                composer = null,
                comment = null,
                durationMs = 1_000L,
                format = "flac",
                sampleRate = 44_100,
                channels = 2,
                bitRate = 900_000,
                relativePath = RELATIVE_PATH,
                filePath = fileA.absolutePath,
                fileSize = fileA.length(),
                blobHash = hash,
                artworkHash = null,
                importedAt = now,
                addedAt = now,
                updatedAt = now,
                lastPlayedAt = null,
                baseRevision = 0,
                dirty = true,
                deletedAt = null,
            ),
        )
        uploadsA.enqueue(TRACK_ID)
        assertEquals(SyncResult.Success(pulled = 0, pushed = 1), engineA.sync())
        assertTrue(fake.blobs.containsKey(hash))

        assertEquals(SyncResult.Success(pulled = 1, pushed = 0), engineB.sync())
        val pulled = checkNotNull(databaseB.trackDao().getById(TRACK_ID))
        assertTrue(pulled.filePath.isEmpty())
        val mirrorB = mirror(databaseB, storageB, transfersB)
        assertEquals(1, mirrorB.download(mirrorB.plan()).downloaded)
        val fileB = storageB.fileFor(RELATIVE_PATH)
        assertArrayEquals(bytes, fileB.readBytes())

        now += 1_000
        databaseA.playlistDao().replaceWithItems(
            PlaylistEntity(
                id = PLAYLIST_ID,
                name = "Mix",
                description = null,
                createdAt = now,
                updatedAt = now,
                baseRevision = 0,
                dirty = true,
                deletedAt = null,
            ),
            listOf(
                PlaylistItemEntity(
                    id = ITEM_ID,
                    playlistId = PLAYLIST_ID,
                    trackId = TRACK_ID,
                    position = 1.0,
                    addedAt = now,
                ),
            ),
        )
        assertEquals(SyncResult.Success(pulled = 1, pushed = 1), engineA.sync())
        engineB.sync()
        assertEquals(1, databaseB.playlistDao().getItems(PLAYLIST_ID).size)

        now += 1_000
        assertEquals(
            DeleteResult.Deleted,
            managerA.delete(TRACK_ID, DeleteScope.Everywhere),
        )
        assertFalse(fileA.exists())
        assertTrue(databaseA.playlistDao().getItems(PLAYLIST_ID).isEmpty())

        // The track delete bumps the playlist on the server, and this push also
        // carries the client's own playlist rewrite with a now-stale revision.
        // Identical content must not become a conflict.
        now += 1_000
        val deleted = engineA.sync()
        assertEquals(SyncResult.Success(pulled = 1, pushed = 2), deleted)
        assertTrue(databaseA.conflictDao().conflictedKeys().isEmpty())
        assertEquals(4L, databaseA.playlistDao().getById(PLAYLIST_ID)!!.baseRevision)
        assertFalse(databaseA.playlistDao().getById(PLAYLIST_ID)!!.dirty)

        now += 1_000
        assertEquals(SyncResult.Success(pulled = 2, pushed = 0), engineB.sync())
        assertNull(databaseB.trackDao().getById(TRACK_ID))
        val tombstone = checkNotNull(databaseB.trackDao().getAnyById(TRACK_ID))
        assertNotNull(tombstone.deletedAt)
        assertFalse(fileB.exists())
        assertTrue(databaseB.playlistDao().getItems(PLAYLIST_ID).isEmpty())

        val beforeRestore = checkNotNull(databaseA.trackDao().getAnyById(TRACK_ID))
        assertEquals(3L, beforeRestore.baseRevision)
        assertFalse(beforeRestore.dirty)
        now += 1_000
        assertEquals(RestoreResult.Restored, managerA.restore(TRACK_ID))
        val restoredA = checkNotNull(databaseA.trackDao().getById(TRACK_ID))
        assertNull(restoredA.deletedAt)
        assertFalse(restoredA.dirty)

        now += 1_000
        assertEquals(SyncResult.Success(pulled = 1, pushed = 0), engineB.sync())
        val restoredB = checkNotNull(databaseB.trackDao().getById(TRACK_ID))
        assertNull(restoredB.deletedAt)
        assertEquals(restoredA.baseRevision, restoredB.baseRevision)

        assertEquals(1, mirrorB.download(mirrorB.plan()).downloaded)
        assertTrue(fileB.exists())
        assertArrayEquals(bytes, fileB.readBytes())
        // Restoring a track does not rebuild membership that the delete removed.
        assertTrue(databaseB.playlistDao().getItems(PLAYLIST_ID).isEmpty())
        assertEquals(fileB.absolutePath, databaseB.trackDao().getById(TRACK_ID)!!.filePath)
    }

    private suspend fun transfers(database: LetheDatabase, url: String): BlobTransferClient {
        val dataStore = DeletePreferencesDataStore()
        val tokens = DeleteTokenStore("device-token")
        val configs = ServerConfigRepository(
            dataStore = dataStore,
            tokenStore = tokens,
            client = OkHttpClient(),
            json = json,
        )
        configs.save(
            ServerConfig(
                id = "server-1",
                name = "Test",
                urls = listOf(url),
                deviceName = "Pixel",
            ),
            "device-token",
        )
        return BlobTransferClient(
            apiFactory = HttpSyncApiFactory(OkHttpClient(), json),
            selector = ServerUrlSelector(configs, dataStore, clock),
            configRepository = configs,
            tokenStore = tokens,
            syncState = SyncStateRepository(database.syncStateDao(), clock),
        )
    }

    private suspend fun uploads(
        database: LetheDatabase,
        storage: LibraryStorage,
        transfers: BlobTransferClient,
    ): UploadQueue = UploadQueue(
        trackDao = database.trackDao(),
        exclusionDao = database.exclusionDao(),
        storage = storage,
        uploader = BlobUploader { hash, file, onProgress ->
            transfers.upload(hash, file, onProgress)
        },
    )

    private suspend fun engine(
        database: LetheDatabase,
        url: String,
        uploads: UploadQueue,
        storage: LibraryStorage,
    ): SyncEngine {
        val dataStore = DeletePreferencesDataStore()
        val tokens = DeleteTokenStore("device-token")
        val configs = ServerConfigRepository(
            dataStore = dataStore,
            tokenStore = tokens,
            client = OkHttpClient(),
            json = json,
        )
        configs.save(
            ServerConfig(
                id = "server-1",
                name = "Test",
                urls = listOf(url),
                deviceName = "Pixel",
            ),
            "device-token",
        )
        return SyncEngine(
            apiFactory = HttpSyncApiFactory(OkHttpClient(), json),
            selector = ServerUrlSelector(configs, dataStore, clock),
            configRepository = configs,
            tokenStore = tokens,
            trackDao = database.trackDao(),
            playlistDao = database.playlistDao(),
            playEventDao = database.playEventDao(),
            conflictDao = database.conflictDao(),
            blobTrashDao = database.blobTrashDao(),
            trackDeletion = TrackDeletion(
                trackDao = database.trackDao(),
                playlistDao = database.playlistDao(),
                blobTrashDao = database.blobTrashDao(),
                storage = storage,
                folderIndexer = FolderIndexer(database.trackDao(), database.folderDao()),
                clock = clock,
            ),
            syncState = SyncStateRepository(database.syncStateDao(), clock),
            mutations = MutationBuilder(
                trackDao = database.trackDao(),
                playlistDao = database.playlistDao(),
                playEventDao = database.playEventDao(),
                conflictDao = database.conflictDao(),
                exclusionDao = database.exclusionDao(),
                json = json,
            ),
            uploads = uploads,
            mirror = MirrorTrigger {},
            json = json,
            clock = clock,
        )
    }

    private fun mirror(
        database: LetheDatabase,
        storage: LibraryStorage,
        transfers: BlobTransferClient,
    ): MirrorManager = MirrorManager(
        trackDao = database.trackDao(),
        exclusionDao = database.exclusionDao(),
        storage = storage,
        preflight = StoragePreflight(FreeSpace { 10L * 1024 * 1024 * 1024 }),
        downloadQueue = DownloadQueue(
            BlobDownloader { hash, destination, onProgress ->
                transfers.download(hash, destination, onProgress)
            },
        ),
        gate = MirrorGate { true },
    )

    private fun dispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.url.encodedPath
            return when {
                path.endsWith("/api/v1/sync/push") -> {
                    val push = json.decodeFromString<PushRequest>(
                        request.body?.utf8().orEmpty(),
                    )
                    MockResponse.Builder()
                        .body(json.encodeToString(fake.push(push.mutations)))
                        .build()
                }
                path.endsWith("/api/v1/sync") -> {
                    val cursor = request.url.queryParameter("cursor")?.toLongOrNull() ?: 0L
                    val limit = request.url.queryParameter("limit")?.toIntOrNull() ?: 500
                    MockResponse.Builder()
                        .body(json.encodeToString(fake.pull(cursor, limit)))
                        .build()
                }
                path.startsWith("/api/v1/blobs/") -> {
                    val hash = path.substringAfterLast('/')
                    val bytes = fake.blobs[hash]
                        ?: return MockResponse.Builder().code(404).build()
                    if (request.method == "HEAD") {
                        MockResponse.Builder()
                            .code(200)
                            .setHeader("Content-Length", bytes.size.toString())
                            .build()
                    } else {
                        MockResponse.Builder()
                            .code(200)
                            .setHeader("Content-Length", bytes.size.toString())
                            .body(Buffer().write(bytes))
                            .build()
                    }
                }
                else -> MockResponse.Builder().code(404).build()
            }
        }
    }

    private companion object {
        const val TRACK_ID = "track-1"
        const val PLAYLIST_ID = "playlist-1"
        const val ITEM_ID = "item-1"
        const val RELATIVE_PATH = "Artist/Album/song.flac"
    }
}

private class DeleteStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}

/**
 * A compact server double for the delete path: revisions, tombstones, blob
 * trash and the playlist bump that a real track delete performs.
 */
private class DeleteServer(private val json: Json) {

    private var revision = 0L
    private val changes = mutableListOf<Change>()
    private val current = mutableMapOf<String, Change>()
    private val applied = mutableMapOf<String, MutationResult>()

    val blobs = linkedMapOf<String, ByteArray>()
    val trashed = linkedSetOf<String>()

    @Synchronized
    fun pull(cursor: Long, limit: Int): PullResponse {
        val page = changes.filter { change -> change.revision > cursor }.take(limit)
        val next = page.lastOrNull()?.revision ?: cursor
        return PullResponse(
            changes = page,
            nextCursor = next,
            hasMore = changes.any { change -> change.revision > next },
        )
    }

    @Synchronized
    fun push(mutations: List<Mutation>): PushResponse = PushResponse(
        mutations.map { mutation -> apply(mutation) },
    )

    private fun apply(mutation: Mutation): MutationResult {
        applied[mutation.mutationId]?.let { result -> return result }

        val key = "${mutation.entityType.wireName}:${mutation.entityId}"
        val existing = current[key]
        if (mutation.entityType == EntityType.PlayEvent) {
            if (existing != null) {
                return MutationResult(
                    mutationId = mutation.mutationId,
                    status = MutationStatus.Applied,
                    revision = existing.revision,
                )
            }
        } else {
            val conflict = when (mutation.op) {
                MutationOp.Restore ->
                    existing == null ||
                        !existing.deleted ||
                        existing.revision != mutation.baseRevision
                MutationOp.Delete ->
                    existing == null ||
                        existing.deleted ||
                        existing.revision != mutation.baseRevision
                MutationOp.Upsert -> if (existing == null) {
                    (mutation.baseRevision ?: 0L) != 0L
                } else {
                    existing.deleted || existing.revision != mutation.baseRevision
                }
                MutationOp.Merge ->
                    existing == null ||
                        existing.deleted ||
                        existing.revision != mutation.baseRevision
            }
            if (conflict) {
                return MutationResult(
                    mutationId = mutation.mutationId,
                    status = MutationStatus.Conflict,
                    revision = existing?.revision,
                    current = existing,
                )
            }
        }

        val payload = mutation.payload?.let { value ->
            when (mutation.entityType) {
                EntityType.Track -> json.decodeFromJsonElement<TrackPayload>(value)
                EntityType.Playlist -> json.decodeFromJsonElement<PlaylistPayload>(value)
                EntityType.PlayEvent -> json.decodeFromJsonElement<PlayEventPayload>(value)
            }
        }
        if (mutation.entityType == EntityType.Track &&
            mutation.op == MutationOp.Upsert &&
            payload is TrackPayload
        ) {
            val previous = existing?.track?.blobHash
            if (previous != null && previous != payload.blobHash && !liveReference(previous)) {
                trashed += previous
            }
        }

        revision += 1
        val appliedRevision = revision
        val change = changeFor(mutation, existing, revision, payload)
        current[key] = change
        changes += change

        if (mutation.entityType == EntityType.Track && mutation.op == MutationOp.Delete) {
            bumpPlaylistsFor(mutation.entityId)
            existing?.track?.blobHash?.let { hash ->
                if (!liveReference(hash)) {
                    trashed += hash
                }
            }
        }
        if (mutation.entityType == EntityType.Track && mutation.op == MutationOp.Restore) {
            existing?.track?.blobHash?.let { hash -> trashed -= hash }
        }

        return MutationResult(
            mutationId = mutation.mutationId,
            status = MutationStatus.Applied,
            revision = appliedRevision,
        ).also { result -> applied[mutation.mutationId] = result }
    }

    /** Matches the real server: a track delete drops items and bumps playlists. */
    private fun bumpPlaylistsFor(trackId: String) {
        val affected = current.values.filter { change ->
            change.entityType == EntityType.Playlist &&
                !change.deleted &&
                change.playlist?.items.orEmpty().any { item -> item.trackId == trackId }
        }
        for (playlist in affected) {
            revision += 1
            val payload = checkNotNull(playlist.playlist).copy(
                items = playlist.playlist.items.filterNot { item -> item.trackId == trackId },
            )
            val updated = playlist.copy(revision = revision, playlist = payload)
            current["${EntityType.Playlist.wireName}:${playlist.entityId}"] = updated
            changes += updated
        }
    }

    private fun liveReference(hash: String): Boolean = current.values.any { change ->
        change.entityType == EntityType.Track &&
            !change.deleted &&
            change.track?.blobHash == hash
    }

    private fun changeFor(
        mutation: Mutation,
        existing: Change?,
        revision: Long,
        payload: Any?,
    ): Change {
        val deleted = mutation.op == MutationOp.Delete
        return when (mutation.entityType) {
            EntityType.Track -> Change(
                entityType = EntityType.Track,
                entityId = mutation.entityId,
                revision = revision,
                deleted = deleted,
                track = (payload as? TrackPayload) ?: existing?.track,
            )
            EntityType.Playlist -> Change(
                entityType = EntityType.Playlist,
                entityId = mutation.entityId,
                revision = revision,
                deleted = deleted,
                playlist = (payload as? PlaylistPayload) ?: existing?.playlist,
            )
            EntityType.PlayEvent -> Change(
                entityType = EntityType.PlayEvent,
                entityId = mutation.entityId,
                revision = revision,
                playEvent = payload as? PlayEventPayload,
            )
        }
    }
}

private class DeletePreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow<Preferences>(emptyPreferences())

    override val data: Flow<Preferences> = state

    override suspend fun updateData(
        transform: suspend (Preferences) -> Preferences,
    ): Preferences {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

private class DeleteTokenStore(private var token: String?) : TokenStore {
    override suspend fun get(): String? = token

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}
