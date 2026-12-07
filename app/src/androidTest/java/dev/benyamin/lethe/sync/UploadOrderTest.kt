package dev.benyamin.lethe.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.data.sync.BlobTransferClient
import dev.benyamin.lethe.data.sync.HttpSyncApiFactory
import dev.benyamin.lethe.data.sync.Mutation
import dev.benyamin.lethe.data.sync.MutationBuilder
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.MutationOp
import dev.benyamin.lethe.data.sync.MutationResult
import dev.benyamin.lethe.data.sync.MutationStatus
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
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.sync.UploadSession
import dev.benyamin.lethe.data.sync.UploadedBlob
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UploadOrderTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: LetheDatabase
    private lateinit var engine: SyncEngine
    private lateinit var uploads: UploadQueue
    private lateinit var storage: LibraryStorage

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val now = 1_700_000_000_000L
    private val events = CopyOnWriteArrayList<String>()
    private val pushed = CopyOnWriteArrayList<Mutation>()
    private val blobSizes = mutableMapOf<String, Long>()
    private val storedHashes = mutableSetOf<String>()
    private val uploadHashes = mutableMapOf<String, String>()
    private val appended = mutableMapOf<String, Long>()
    private var blobFailure = false

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        storage = UploadTestStorage(
            File(context.cacheDir, "upload-order-test").apply { deleteRecursively() },
        )
        blobSizes.clear()
        storedHashes.clear()
        uploadHashes.clear()
        appended.clear()
        events.clear()
        pushed.clear()
        blobFailure = false
        server = MockWebServer()
        server.dispatcher = dispatcher()
        server.start()

        val dataStore = UploadTestPreferencesDataStore()
        val tokens = UploadTestTokenStore("device-token")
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
        val transfers = BlobTransferClient(
            apiFactory = HttpSyncApiFactory(OkHttpClient(), json),
            selector = selector,
            configRepository = configs,
            tokenStore = tokens,
            syncState = SyncStateRepository(database.syncStateDao(), clock),
        )
        uploads = UploadQueue(
            trackDao = database.trackDao(),
            exclusionDao = database.exclusionDao(),
            storage = storage,
            uploader = { hash, file, onProgress -> transfers.upload(hash, file, onProgress) },
        )
        engine = SyncEngine(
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

    @After
    fun tearDown() {
        server.close()
        database.close()
    }

    @Test
    fun uploadsTheBlobBeforePushingItsTrack() = runBlocking {
        val track = insertTrack("track-1")

        val result = engine.sync()

        assertEquals(SyncResult.Success(pulled = 0, pushed = 1), result)
        assertEquals(
            listOf("pull", "head", "upload", "append", "complete", "push"),
            events.map { event -> event.substringBefore(':') },
        )
        assertTrue(events.indexOfFirst { it.startsWith("complete") } < events.indexOf("push"))
        val mutation = pushed.single()
        assertEquals(MutationOp.Upsert, mutation.op)
        val payload = json.decodeFromJsonElement<TrackPayload>(mutation.payload!!)
        assertEquals(track.blobHash, payload.blobHash)
        val stored = database.trackDao().getById(track.id)!!
        assertFalse(stored.dirty)
        assertEquals(1L, stored.baseRevision)
    }

    @Test
    fun blobFailureLeavesTheTrackDirtyAndPushesNothing() = runBlocking {
        blobFailure = true
        val track = insertTrack("track-1")

        val result = engine.sync()

        assertTrue(result is SyncResult.Partial)
        assertTrue((result as SyncResult.Partial).error!!.contains("not on the server"))
        assertTrue(pushed.isEmpty())
        assertFalse(events.contains("push"))
        assertTrue(events.any { event -> event == "upload:${track.blobHash}" })
        assertTrue(database.trackDao().getById(track.id)!!.dirty)
        assertTrue(storedHashes.isEmpty())
    }

    @Test
    fun threeImportsProduceThreeBlobsAndThreePushedTracks() = runBlocking {
        val tracks = listOf("track-1", "track-2", "track-3").map { id -> insertTrack(id) }

        val result = engine.sync()

        assertEquals(SyncResult.Success(pulled = 0, pushed = 3), result)
        assertEquals(tracks.map { track -> track.blobHash }.toSet(), storedHashes)
        assertEquals(3, pushed.size)
        val pushedHashes = pushed.map { mutation ->
            json.decodeFromJsonElement<TrackPayload>(mutation.payload!!).blobHash
        }.toSet()
        assertEquals(storedHashes, pushedHashes)
        assertEquals(1, events.count { event -> event == "push" })
        assertTrue(
            events.indexOf("push") > events.indexOfLast { event -> event.startsWith("complete") },
        )
        tracks.forEach { track ->
            assertFalse(database.trackDao().getById(track.id)!!.dirty)
        }
    }

    private suspend fun insertTrack(id: String): TrackEntity {
        val file = storage.fileFor("Root/$id.flac").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(64 * 1024) { index -> ((index * 13) xor id.hashCode()).toByte() })
        }
        val hash = sha256(file)
        blobSizes[hash] = file.length()
        val track = TrackEntity(
            id = id,
            title = "Song $id",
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
            relativePath = "Root/$id.flac",
            filePath = file.absolutePath,
            fileSize = file.length(),
            blobHash = hash,
            artworkHash = null,
            importedAt = now,
            addedAt = now,
            updatedAt = now,
            lastPlayedAt = null,
            baseRevision = 0,
            dirty = true,
            deletedAt = null,
        )
        database.trackDao().upsert(track)
        uploads.enqueue(track.id)
        return track
    }

    private fun dispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.url.encodedPath
            return when {
                path == "/api/v1/sync" && request.method == "GET" -> {
                    events += "pull"
                    val cursor = request.url.queryParameter("cursor")?.toLongOrNull() ?: 0L
                    MockResponse.Builder()
                        .body(
                            json.encodeToString(
                                PullResponse(
                                    changes = emptyList(),
                                    nextCursor = cursor,
                                    hasMore = false,
                                ),
                            ),
                        )
                        .build()
                }
                path == "/api/v1/sync/push" -> {
                    events += "push"
                    val body = json.decodeFromString<PushRequest>(
                        request.body?.utf8().orEmpty(),
                    )
                    pushed += body.mutations
                    MockResponse.Builder()
                        .body(
                            json.encodeToString(
                                PushResponse(
                                    body.mutations.map { mutation ->
                                        MutationResult(
                                            mutationId = mutation.mutationId,
                                            status = MutationStatus.Applied,
                                            revision = 1,
                                        )
                                    },
                                ),
                            ),
                        )
                        .build()
                }
                path.startsWith("/api/v1/blobs/") && request.method == "HEAD" -> {
                    val hash = path.substringAfterLast('/')
                    events += "head:$hash"
                    val size = blobSizes[hash]
                    if (size != null && hash in storedHashes) {
                        MockResponse.Builder()
                            .code(200)
                            .setHeader("Content-Length", size.toString())
                            .build()
                    } else {
                        MockResponse.Builder().code(404).build()
                    }
                }
                path.startsWith("/api/v1/blobs/") && path.endsWith("/uploads") -> {
                    val hash = path.removeSuffix("/uploads").substringAfterLast('/')
                    events += "upload:$hash"
                    if (blobFailure) {
                        MockResponse.Builder().code(500).build()
                    } else {
                        val uploadId = "upload-${hash.take(8)}"
                        uploadHashes[uploadId] = hash
                        MockResponse.Builder()
                            .code(201)
                            .body(
                                json.encodeToString(
                                    UploadSession(uploadId, 0, false),
                                ),
                            )
                            .build()
                    }
                }
                path.startsWith("/api/v1/uploads/") && request.method == "PATCH" -> {
                    val uploadId = path.substringAfterLast('/')
                    val hash = uploadHashes[uploadId]
                    if (hash == null) {
                        MockResponse.Builder().code(404).build()
                    } else {
                        events += "append:$hash"
                        val offset = appended.getOrDefault(uploadId, 0L) + request.bodySize
                        appended[uploadId] = offset
                        MockResponse.Builder()
                            .code(200)
                            .setHeader("Upload-Offset", offset.toString())
                            .body("""{"upload_id":"$uploadId","offset":$offset}""")
                            .build()
                    }
                }
                path.startsWith("/api/v1/uploads/") && path.endsWith("/complete") -> {
                    val uploadId = path.removeSuffix("/complete").substringAfterLast('/')
                    val hash = uploadHashes[uploadId]
                    val size = hash?.let { blobSizes[it] }
                    if (hash == null || size == null) {
                        MockResponse.Builder().code(404).build()
                    } else {
                        events += "complete:$hash"
                        storedHashes += hash
                        MockResponse.Builder()
                            .code(201)
                            .body(json.encodeToString(UploadedBlob(hash, size)))
                            .build()
                    }
                }
                else -> MockResponse.Builder().code(404).build()
            }
        }
    }
}

private class UploadTestPreferencesDataStore : DataStore<Preferences> {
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

private class UploadTestTokenStore(private var token: String?) : TokenStore {
    override suspend fun get(): String? = token

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}

private class UploadTestStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}
