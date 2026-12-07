package dev.benyamin.lethe.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.data.sync.BlobUploader
import dev.benyamin.lethe.data.sync.Change
import dev.benyamin.lethe.data.sync.EntityType
import dev.benyamin.lethe.data.sync.HttpSyncApiFactory
import dev.benyamin.lethe.data.sync.Mutation
import dev.benyamin.lethe.data.sync.MutationBuilder
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.MutationResult
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.MutationOp
import dev.benyamin.lethe.data.sync.PlayEventPayload
import dev.benyamin.lethe.data.sync.PlaylistPayload
import dev.benyamin.lethe.data.sync.PullResponse
import dev.benyamin.lethe.data.sync.PushRequest
import dev.benyamin.lethe.data.sync.PushResponse
import dev.benyamin.lethe.data.sync.ServerConfig
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.SyncEngine
import dev.benyamin.lethe.data.sync.SyncResult
import dev.benyamin.lethe.data.sync.SyncStateRepository
import dev.benyamin.lethe.data.sync.TokenStore
import dev.benyamin.lethe.data.sync.TrackPayload
import dev.benyamin.lethe.data.sync.TransferResult
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.sync.wireName
import dev.benyamin.lethe.util.Clock
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MetadataSyncTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var databaseA: LetheDatabase
    private lateinit var databaseB: LetheDatabase
    private lateinit var engineA: SyncEngine
    private lateinit var engineB: SyncEngine
    private var now = 1_700_000_000_000L

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        databaseA = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        databaseB = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()

        val fakeServer = FakeSyncServer(json)
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                return when {
                    path.endsWith("/api/v1/sync/push") -> {
                        val body = request.body?.utf8().orEmpty()
                        val push = json.decodeFromString<PushRequest>(body)
                        MockResponse.Builder()
                            .body(json.encodeToString(fakeServer.push(push.mutations)))
                            .build()
                    }
                    path.endsWith("/api/v1/sync") -> {
                        val cursor = request.url.queryParameter("cursor")?.toLongOrNull() ?: 0L
                        val limit = request.url.queryParameter("limit")?.toIntOrNull() ?: 500
                        MockResponse.Builder()
                            .body(json.encodeToString(fakeServer.pull(cursor, limit)))
                            .build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()

        engineA = createEngine(databaseA)
        engineB = createEngine(databaseB)
    }

    @After
    fun tearDown() {
        server.close()
        databaseA.close()
        databaseB.close()
    }

    @Test
    fun metadataConvergesBetweenTwoDevices() = runBlocking {
        val trackId = UUID.randomUUID().toString()
        val playlistId = UUID.randomUUID().toString()
        val itemId = UUID.randomUUID().toString()
        val eventId = UUID.randomUUID().toString()
        val deviceId = UUID.randomUUID().toString()

        val track = TrackEntity(
            id = trackId,
            title = "Song",
            artist = "Artist",
            album = "Album",
            albumArtist = "Artist",
            year = 2026,
            trackNo = 1,
            discNo = 1,
            genre = "Rock",
            composer = null,
            comment = null,
            durationMs = 180_000,
            format = "flac",
            sampleRate = 44_100,
            channels = 2,
            bitRate = 900_000,
            relativePath = "Album/Song.flac",
            filePath = "/music/Album/Song.flac",
            fileSize = 1_000,
            blobHash = "a".repeat(64),
            artworkHash = null,
            importedAt = now,
            addedAt = now,
            updatedAt = now,
            lastPlayedAt = null,
            baseRevision = 0,
            dirty = true,
            deletedAt = null,
        )
        databaseA.trackDao().upsert(track)
        databaseA.playlistDao().upsert(
            PlaylistEntity(
                id = playlistId,
                name = "Mix",
                description = null,
                createdAt = now,
                updatedAt = now,
                baseRevision = 0,
                dirty = true,
                deletedAt = null,
            ),
        )
        databaseA.playlistDao().upsertItems(
            listOf(
                PlaylistItemEntity(
                    id = itemId,
                    playlistId = playlistId,
                    trackId = trackId,
                    position = 1.0,
                    addedAt = now,
                ),
            ),
        )
        databaseA.playEventDao().insert(
            PlayEventEntity(
                id = eventId,
                trackId = trackId,
                deviceId = deviceId,
                playedAtUtc = now,
                offsetMinutes = 0,
                durationMs = 180_000,
                listenedMs = 180_000,
                completed = true,
                skipped = false,
                titleSnapshot = "Song",
                artistSnapshot = "Artist",
                albumSnapshot = "Album",
                genreSnapshot = "Rock",
                artworkHashSnapshot = null,
                createdAt = now,
                synced = false,
            ),
        )

        assertEquals(SyncResult.Success(pulled = 0, pushed = 3), engineA.sync())
        assertEquals(SyncResult.Success(pulled = 3, pushed = 0), engineB.sync())

        val pulledTrack = databaseB.trackDao().getById(trackId)!!
        assertEquals("Song", pulledTrack.title)
        assertEquals("Album/Song.flac", pulledTrack.relativePath)
        val pulledItems = databaseB.playlistDao().getItems(playlistId)
        assertEquals(1, pulledItems.size)
        assertEquals(itemId, pulledItems.single().id)
        val pulledEvents = databaseB.playEventDao().observeAll().first()
        assertEquals(1, pulledEvents.size)
        assertTrue(pulledEvents.single().synced)

        val editedTrack = databaseB.trackDao().getById(trackId)!!
        databaseB.trackDao().upsert(
            editedTrack.copy(
                title = "Song (Remix)",
                updatedAt = now + 100,
                baseRevision = editedTrack.baseRevision,
                dirty = true,
            ),
        )
        val editedPlaylist = databaseB.playlistDao().getById(playlistId)!!
        databaseB.playlistDao().upsert(
            editedPlaylist.copy(name = "Mix 2", updatedAt = now + 100, dirty = true),
        )

        assertEquals(SyncResult.Success(pulled = 0, pushed = 2), engineB.sync())

        val resultA = engineA.sync()
        assertEquals(5, (resultA as SyncResult.Success).pulled)
        assertEquals(0, resultA.pushed)

        assertEquals("Song (Remix)", databaseA.trackDao().getById(trackId)!!.title)
        assertEquals("Mix 2", databaseA.playlistDao().getById(playlistId)!!.name)
        assertEquals(5L, databaseA.syncStateDao().getNow()!!.cursor)

        // B acknowledges its own pushed revisions on the next pull without
        // applying them twice.
        assertEquals(SyncResult.Success(pulled = 2, pushed = 0), engineB.sync())
        assertEquals(5L, databaseB.syncStateDao().getNow()!!.cursor)
        assertEquals("Song (Remix)", databaseB.trackDao().getById(trackId)!!.title)
    }

    private suspend fun createEngine(database: LetheDatabase): SyncEngine {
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
                name = "Test",
                urls = listOf(server.url("/").toString().trimEnd('/')),
                deviceName = "Pixel",
            ),
            "device-token",
        )
        val clock = Clock { now }
        val selector = ServerUrlSelector(configs, dataStore, clock)
        val mutations = MutationBuilder(
            trackDao = database.trackDao(),
            playlistDao = database.playlistDao(),
            playEventDao = database.playEventDao(),
            conflictDao = database.conflictDao(),
            exclusionDao = database.exclusionDao(),
            json = json,
        )
        val storage = object : LibraryStorage {
            private val root = File(context.cacheDir, "metadata-sync").apply { mkdirs() }

            override val musicDir: File = root
            override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

            override fun fileFor(relativePath: String): File =
                File(root, relativePath).apply {
                    parentFile?.mkdirs()
                    if (!exists()) {
                        writeBytes(byteArrayOf(0))
                    }
                }

            override fun artworkFile(hash: String): File = File(artworkDir, hash)
        }
        val uploads = UploadQueue(
            trackDao = database.trackDao(),
            exclusionDao = database.exclusionDao(),
            storage = storage,
            uploader = BlobUploader { hash, _, _ -> TransferResult.Success(hash, 0) },
        )
        return SyncEngine(
            apiFactory = HttpSyncApiFactory(OkHttpClient(), json),
            selector = selector,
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
            mutations = mutations,
            uploads = uploads,
            mirror = MirrorTrigger {},
            json = json,
            clock = clock,
        )
    }
}

private class InMemoryPreferencesDataStore : DataStore<Preferences> {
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

private class MemoryTokenStore(private var token: String?) : TokenStore {
    override suspend fun get(): String? = token

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}

/** Minimal in-memory implementation of the server's revision and push rules. */
private class FakeSyncServer(private val json: Json) {

    private var revision = 0L
    private val changes = mutableListOf<Change>()
    private val current = mutableMapOf<String, Change>()
    private val applied = mutableMapOf<String, MutationResult>()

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
        } else if (existing == null) {
            if ((mutation.baseRevision ?: 0L) != 0L) {
                return conflict(mutation, null)
            }
        } else if (existing.deleted || existing.revision != mutation.baseRevision) {
            return conflict(mutation, existing)
        }

        revision += 1
        val change = changeFor(mutation, revision)
        current[key] = change
        changes += change
        return MutationResult(
            mutationId = mutation.mutationId,
            status = MutationStatus.Applied,
            revision = revision,
        ).also { result -> applied[mutation.mutationId] = result }
    }

    private fun conflict(mutation: Mutation, existing: Change?): MutationResult =
        MutationResult(
            mutationId = mutation.mutationId,
            status = MutationStatus.Conflict,
            revision = existing?.revision,
            current = existing,
        )

    private fun changeFor(mutation: Mutation, revision: Long): Change {
        val deleted = mutation.op == MutationOp.Delete
        return when (mutation.entityType) {
            EntityType.Track -> Change(
                entityType = EntityType.Track,
                entityId = mutation.entityId,
                revision = revision,
                deleted = deleted,
                track = mutation.payload?.let { payload ->
                    json.decodeFromJsonElement<TrackPayload>(payload)
                },
            )
            EntityType.Playlist -> Change(
                entityType = EntityType.Playlist,
                entityId = mutation.entityId,
                revision = revision,
                deleted = deleted,
                playlist = mutation.payload?.let { payload ->
                    json.decodeFromJsonElement<PlaylistPayload>(payload)
                },
            )
            EntityType.PlayEvent -> Change(
                entityType = EntityType.PlayEvent,
                entityId = mutation.entityId,
                revision = revision,
                playEvent = mutation.payload?.let { payload ->
                    json.decodeFromJsonElement<PlayEventPayload>(payload)
                },
            )
        }
    }
}
