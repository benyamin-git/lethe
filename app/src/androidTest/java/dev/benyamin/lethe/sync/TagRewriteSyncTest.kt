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
import dev.benyamin.lethe.data.library.BlobHasher
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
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
import dev.benyamin.lethe.data.sync.UploadSession
import dev.benyamin.lethe.data.sync.UploadedBlob
import dev.benyamin.lethe.data.sync.wireName
import dev.benyamin.lethe.data.tags.TagFileWriter
import dev.benyamin.lethe.data.tags.TagWriteResult
import dev.benyamin.lethe.data.tags.TagWriter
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TagRewriteSyncTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var fake: RewriteServer
    private lateinit var databaseA: LetheDatabase
    private lateinit var databaseB: LetheDatabase
    private lateinit var storageA: RewriteStorage
    private lateinit var storageB: RewriteStorage
    private lateinit var engineA: SyncEngine
    private lateinit var engineB: SyncEngine
    private lateinit var uploadsA: UploadQueue
    private lateinit var uploadsB: UploadQueue
    private lateinit var transfersB: BlobTransferClient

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
        storageA = RewriteStorage(File(context.cacheDir, "rewrite-a").apply { deleteRecursively() })
        storageB = RewriteStorage(File(context.cacheDir, "rewrite-b").apply { deleteRecursively() })

        fake = RewriteServer(json)
        server = MockWebServer()
        server.dispatcher = dispatcher()
        server.start()

        val url = server.url("/").toString().trimEnd('/')
        val transfersA = transfers(databaseA, url)
        transfersB = transfers(databaseB, url)
        uploadsA = uploads(databaseA, storageA, transfersA)
        uploadsB = uploads(databaseB, storageB, transfersB)
        engineA = engine(databaseA, url, uploadsA, storageA)
        engineB = engine(databaseB, url, uploadsB, storageB)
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
    fun aRewriteOnOneDeviceReplacesTheFileOnTheOther() = runBlocking {
        val original = "original audio".toByteArray()
        val rewritten = "rewritten audio!".toByteArray()
        val fileA = storageA.fileFor(RELATIVE_PATH).apply {
            parentFile?.mkdirs()
            writeBytes(original)
        }
        val oldHash = sha256(fileA)
        databaseA.trackDao().upsert(
            TrackEntity(
                id = TRACK_ID,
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
                durationMs = 1_000L,
                format = "flac",
                sampleRate = 44_100,
                channels = 2,
                bitRate = 900_000,
                relativePath = RELATIVE_PATH,
                filePath = fileA.absolutePath,
                fileSize = fileA.length(),
                blobHash = oldHash,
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
        assertTrue(fake.blobs.containsKey(oldHash))

        assertEquals(SyncResult.Success(pulled = 1, pushed = 0), engineB.sync())
        val pulled = checkNotNull(databaseB.trackDao().getById(TRACK_ID))
        assertTrue(pulled.filePath.isEmpty())
        assertEquals(oldHash, pulled.blobHash)

        val mirrorB = mirror(databaseB, storageB, transfersB)
        assertEquals(1, mirrorB.download(mirrorB.plan()).downloaded)
        val fileB = storageB.fileFor(RELATIVE_PATH)
        assertArrayEquals(original, fileB.readBytes())
        assertEquals(fileB.absolutePath, databaseB.trackDao().getById(TRACK_ID)!!.filePath)

        now += 1_000
        val writer = TagWriter(
            trackDao = databaseA.trackDao(),
            blobTrashDao = databaseA.blobTrashDao(),
            storage = storageA,
            blobHasher = BlobHasher(),
            clock = clock,
            fileWriter = TagFileWriter { file, _ ->
                file.writeBytes(rewritten)
                true
            },
        )
        val write = writer.write(TRACK_ID) as TagWriteResult.Success
        assertEquals(oldHash, databaseA.blobTrashDao().pending().single().hash)

        uploadsA.enqueue(TRACK_ID)
        assertEquals(SyncResult.Success(pulled = 1, pushed = 1), engineA.sync())
        assertTrue(databaseA.blobTrashDao().pending().isEmpty())
        assertEquals(setOf(oldHash), fake.trashed)
        assertTrue(fake.blobs.containsKey(write.newHash))

        assertEquals(SyncResult.Success(pulled = 1, pushed = 0), engineB.sync())
        var stored = checkNotNull(databaseB.trackDao().getById(TRACK_ID))
        assertEquals(oldHash, stored.blobHash)
        assertEquals(write.newHash, stored.downloadHash)
        assertArrayEquals(original, fileB.readBytes())

        assertEquals(1, mirrorB.download(mirrorB.plan()).downloaded)
        stored = checkNotNull(databaseB.trackDao().getById(TRACK_ID))
        assertEquals(write.newHash, stored.blobHash)
        assertNull(stored.downloadHash)
        assertEquals(fileB.absolutePath, stored.filePath)
        assertArrayEquals(rewritten, fileB.readBytes())
        assertEquals(write.newHash, sha256(fileB))
    }

    private suspend fun transfers(database: LetheDatabase, url: String): BlobTransferClient {
        val dataStore = RewritePreferencesDataStore()
        val tokens = RewriteTokenStore("device-token")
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
        val dataStore = RewritePreferencesDataStore()
        val tokens = RewriteTokenStore("device-token")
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
                path.startsWith("/api/v1/blobs/") && path.endsWith("/uploads") -> {
                    val hash = path.removeSuffix("/uploads").substringAfterLast('/')
                    MockResponse.Builder()
                        .code(201)
                        .body(json.encodeToString(fake.createUpload(hash)))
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
                        val range = request.headers["Range"]
                        val start = range
                            ?.removePrefix("bytes=")
                            ?.removeSuffix("-")
                            ?.toIntOrNull()
                            ?: 0
                        MockResponse.Builder()
                            .code(if (start > 0) 206 else 200)
                            .setHeader("Content-Length", (bytes.size - start).toString())
                            .body(Buffer().write(bytes, start, bytes.size - start))
                            .build()
                    }
                }
                path.startsWith("/api/v1/uploads/") && request.method == "PATCH" -> {
                    val id = path.substringAfterLast('/')
                    val body = request.body?.toByteArray() ?: ByteArray(0)
                    val offset = fake.append(id, body)
                    MockResponse.Builder()
                        .code(200)
                        .setHeader("Upload-Offset", offset.toString())
                        .body("""{"upload_id":"$id","offset":$offset}""")
                        .build()
                }
                path.startsWith("/api/v1/uploads/") && path.endsWith("/complete") -> {
                    val id = path.removeSuffix("/complete").substringAfterLast('/')
                    val result = fake.complete(id)
                        ?: return MockResponse.Builder().code(404).build()
                    MockResponse.Builder()
                        .code(201)
                        .body(json.encodeToString(result))
                        .build()
                }
                else -> MockResponse.Builder().code(404).build()
            }
        }
    }

    private companion object {
        const val TRACK_ID = "track-1"
        const val RELATIVE_PATH = "Artist/Album/song.flac"
    }
}

private class RewriteStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}

private class RewriteServer(private val json: Json) {

    private var revision = 0L
    private val changes = mutableListOf<Change>()
    private val current = mutableMapOf<String, Change>()
    private val applied = mutableMapOf<String, MutationResult>()
    private val uploads = mutableMapOf<String, Pair<String, ByteArray>>()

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

    @Synchronized
    fun createUpload(hash: String): UploadSession {
        val id = "upload-${uploads.size + 1}"
        uploads[id] = hash to ByteArray(0)
        return UploadSession(id, 0, false)
    }

    @Synchronized
    fun append(id: String, bytes: ByteArray): Long {
        val (hash, existing) = uploads[id] ?: return 0
        val combined = existing + bytes
        uploads[id] = hash to combined
        return combined.size.toLong()
    }

    @Synchronized
    fun complete(id: String): UploadedBlob? {
        val (hash, bytes) = uploads.remove(id) ?: return null
        blobs[hash] = bytes
        return UploadedBlob(hash, bytes.size.toLong())
    }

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
            if (previous != null && previous != payload.blobHash) {
                val stillReferenced = current.values.any { change ->
                    change.entityType == EntityType.Track &&
                        !change.deleted &&
                        change.entityId != mutation.entityId &&
                        change.track?.blobHash == previous
                }
                if (!stillReferenced) {
                    trashed += previous
                }
            }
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

private class RewritePreferencesDataStore : DataStore<Preferences> {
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

private class RewriteTokenStore(private var token: String?) : TokenStore {
    override suspend fun get(): String? = token

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}
