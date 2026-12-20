package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.FakeBlobTrashDao
import dev.benyamin.lethe.data.FakeDownloadDao
import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakePlayEventDao
import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.data.settings.TransferBlock
import dev.benyamin.lethe.data.settings.TransferGate
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.util.Clock
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SyncEngineTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val clock = Clock { now }
    private var now = 1_000L

    private val dataStore = InMemoryPreferencesDataStore()
    private val tokens = MemoryTokenStore("device-token")
    private val configs = ServerConfigRepository(
        dataStore = dataStore,
        tokenStore = tokens,
        client = OkHttpClient(),
        json = json,
    )
    private val selector = ServerUrlSelector(configs, dataStore, clock)
    private val tracks = FakeTrackDao()
    private val downloads = FakeDownloadDao()
    private val exclusions = FakeExclusionDao()
    private val storage = object : LibraryStorage {
        private val root = File("build/tmp/sync-engine-test").apply { mkdirs() }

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
    private val uploaded = mutableListOf<String>()
    private var transferBlock: TransferBlock? = null
    private val uploads = UploadQueue(
        trackDao = tracks,
        exclusionDao = exclusions,
        storage = storage,
        uploader = BlobUploader { hash, _, _ ->
            uploaded += hash
            TransferResult.Success(hash, 0)
        },
    )
    private val playlists = FakePlaylistDao()
    private val events = FakePlayEventDao()
    private val conflicts = FakeConflictDao()
    private val trash = FakeBlobTrashDao()
    private val stateDao = FakeSyncStateDao()
    private val state = SyncStateRepository(stateDao, clock)
    private val mutations = MutationBuilder(tracks, playlists, events, conflicts, exclusions, json)
    private val deletion = TrackDeletion(
        trackDao = tracks,
        playlistDao = playlists,
        blobTrashDao = trash,
        storage = storage,
        folderIndexer = FolderIndexer(tracks, FakeFolderDao()),
        clock = clock,
        downloadDao = downloads,
    )
    private val factory = FakeSyncApiFactory()
    private val engine = SyncEngine(
        apiFactory = factory,
        selector = selector,
        configRepository = configs,
        tokenStore = tokens,
        trackDao = tracks,
        playlistDao = playlists,
        playEventDao = events,
        conflictDao = conflicts,
        blobTrashDao = trash,
        trackDeletion = deletion,
        syncState = state,
        mutations = mutations,
        uploads = uploads,
        mirror = MirrorTrigger {},
        transferGate = TransferGate { transferBlock },
        json = json,
        clock = clock,
    )

    private val firstUrl = "https://one.example"
    private val secondUrl = "https://two.example"

    @Before
    fun setUp() = runBlocking {
        configs.save(
            ServerConfig(
                id = "server-1",
                name = "Home",
                urls = listOf(firstUrl, secondUrl),
                deviceName = "Pixel",
            ),
            "device-token",
        )
    }

    @Test
    fun pullAppliesChangesAndPushSendsDirtyRows() = runBlocking {
        val localId = UUID.randomUUID().toString()
        val remoteId = UUID.randomUUID().toString()
        val playlistId = UUID.randomUUID().toString()
        val localTrack = trackEntity(id = localId, title = "Local")
            .copy(updatedAt = 100, baseRevision = 0)
        tracks.storedById[localId] = localTrack
        playlists.playlists[playlistId] = PlaylistEntity(
            id = playlistId,
            name = "Mix",
            description = null,
            createdAt = 100,
            updatedAt = 100,
            baseRevision = 0,
            dirty = true,
            deletedAt = null,
        )
        playlists.items[playlistId] = mutableListOf(
            PlaylistItemEntity(
                id = UUID.randomUUID().toString(),
                playlistId = playlistId,
                trackId = localId,
                position = 1.0,
                addedAt = 100,
            ),
        )
        val event = PlayEventEntity(
            id = UUID.randomUUID().toString(),
            trackId = localId,
            deviceId = UUID.randomUUID().toString(),
            playedAtUtc = 200,
            offsetMinutes = 0,
            durationMs = 180_000,
            listenedMs = 180_000,
            completed = true,
            skipped = false,
            titleSnapshot = "Local",
            artistSnapshot = "Artist",
            albumSnapshot = "Album",
            genreSnapshot = "Rock",
            artworkHashSnapshot = null,
            createdAt = 200,
            synced = false,
        )
        events.events += event

        val remotePayload = mutations.trackPayload(
            trackEntity(id = remoteId, title = "Remote").copy(
                blobHash = "b".repeat(64),
                dirty = false,
            ),
        )
        val api = FakeSyncApi(
            pullHandler = { _, _ ->
                PullResponse(
                    changes = listOf(
                        Change(
                            entityType = EntityType.Track,
                            entityId = remoteId,
                            revision = 5,
                            track = remotePayload,
                        ),
                    ),
                    nextCursor = 5,
                    hasMore = false,
                )
            },
        )
        api.pushHandler = { batch ->
            PushResponse(
                batch.mapIndexed { index, mutation ->
                    MutationResult(
                        mutationId = mutation.mutationId,
                        status = MutationStatus.Applied,
                        revision = 10L + index,
                    )
                },
            )
        }
        factory.apiForUrl = { api }

        val result = engine.sync()

        assertEquals(SyncResult.Success(pulled = 1, pushed = 3), result)
        val remote = tracks.storedById.getValue(remoteId)
        assertEquals("Remote", remote.title)
        assertEquals("", remote.filePath)
        assertEquals(5L, remote.baseRevision)
        assertFalse(remote.dirty)
        assertEquals(5L, state.snapshot().cursor)
        assertFalse(tracks.storedById.getValue(localId).dirty)
        assertFalse(playlists.playlists.getValue(playlistId).dirty)
        assertTrue(events.events.single().synced)
        assertEquals(
            listOf(EntityType.Track, EntityType.Playlist, EntityType.PlayEvent),
            api.pushes.single().map { mutation -> mutation.entityType },
        )
    }

    @Test
    fun remoteTombstoneDeletesTheLocalFile() = runBlocking {
        val trackId = UUID.randomUUID().toString()
        val file = storage.fileFor("Root/$trackId.flac")
        assertTrue(file.exists())
        downloads.upsert(
            DownloadItemEntity(
                id = "download-$trackId",
                batchId = "batch",
                batchTotal = 1,
                youtubeId = "dQw4w9WgXcQ",
                sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                kind = "video",
                title = "Song",
                artist = "Artist",
                channel = "Channel",
                playlistTitle = null,
                playlistIndex = null,
                durationMs = 1_000L,
                thumbnailUrl = null,
                format = "mp3",
                embedTags = false,
                status = "Completed",
                createdAt = 100L,
                trackId = trackId,
                completedAt = 100L,
                updatedAt = 100L,
            ),
        )
        tracks.storedById[trackId] = trackEntity(id = trackId, filePath = file.absolutePath)
            .copy(
                relativePath = "Root/$trackId.flac",
                baseRevision = 3,
                dirty = false,
                updatedAt = 100,
            )
        val api = FakeSyncApi(
            pullHandler = { _, _ ->
                PullResponse(
                    changes = listOf(
                        Change(
                            entityType = EntityType.Track,
                            entityId = trackId,
                            revision = 4,
                            deleted = true,
                        ),
                    ),
                    nextCursor = 4,
                    hasMore = false,
                )
            },
        )
        factory.apiForUrl = { api }

        assertEquals(SyncResult.Success(pulled = 1, pushed = 0), engine.sync())

        assertFalse(file.exists())
        assertTrue(downloads.items.isEmpty())
        val tombstone = tracks.storedById.getValue(trackId)
        assertEquals(4L, tombstone.baseRevision)
        assertFalse(tombstone.dirty)
        assertNotNull(tombstone.deletedAt)
    }

    @Test
    fun anUnresolvedConflictKeepsTheFileWhenTheServerTombstonesIt() = runBlocking {
        val trackId = UUID.randomUUID().toString()
        val file = storage.fileFor("Root/$trackId.flac")
        tracks.storedById[trackId] = trackEntity(id = trackId, filePath = file.absolutePath)
            .copy(
                relativePath = "Root/$trackId.flac",
                baseRevision = 3,
                dirty = true,
                updatedAt = 100,
            )
        conflicts.insert(
            ConflictEntity(
                id = UUID.randomUUID().toString(),
                entityType = "track",
                entityId = trackId,
                field = null,
                mineJson = "{}",
                serverJson = "null",
                baseRevision = 3,
                serverRevision = 4,
                createdAt = 100,
            ),
        )
        val api = FakeSyncApi(
            pullHandler = { _, _ ->
                PullResponse(
                    changes = listOf(
                        Change(
                            entityType = EntityType.Track,
                            entityId = trackId,
                            revision = 4,
                            deleted = true,
                        ),
                    ),
                    nextCursor = 4,
                    hasMore = false,
                )
            },
        )
        factory.apiForUrl = { api }

        engine.sync()

        assertTrue(file.exists())
        assertNull(tracks.storedById.getValue(trackId).deletedAt)
    }

    @Test
    fun blockedTransfersKeepDirtyAudioOffThePushAndReportTheReason() = runBlocking {
        val trackId = UUID.randomUUID().toString()
        tracks.storedById[trackId] = trackEntity(id = trackId)
            .copy(updatedAt = 100, baseRevision = 0)
        transferBlock = TransferBlock.Metered

        val result = engine.sync()

        assertEquals(
            SyncResult.Partial(
                conflicts = 0,
                error = "Some audio files are not on the server yet",
                transfersBlocked = TransferBlock.Metered,
            ),
            result,
        )
        assertTrue(uploaded.isEmpty())
        assertTrue(tracks.storedById.getValue(trackId).dirty)
    }

    @Test
    fun favouriteIsPushedAndAppliedFromTheServer() = runBlocking {
        val localId = UUID.randomUUID().toString()
        tracks.storedById[localId] = trackEntity(id = localId, title = "Local Favourite")
            .copy(updatedAt = 100, baseRevision = 0, favourite = true)
        val remoteId = UUID.randomUUID().toString()
        val remotePayload = mutations.trackPayload(
            trackEntity(id = remoteId, title = "Remote Favourite").copy(
                blobHash = "c".repeat(64),
                dirty = false,
                favourite = true,
            ),
        )
        val api = FakeSyncApi(
            pullHandler = { _, _ ->
                PullResponse(
                    changes = listOf(
                        Change(
                            entityType = EntityType.Track,
                            entityId = remoteId,
                            revision = 5,
                            track = remotePayload,
                        ),
                    ),
                    nextCursor = 5,
                    hasMore = false,
                )
            },
        )
        api.pushHandler = { batch ->
            PushResponse(
                batch.map { mutation ->
                    MutationResult(
                        mutationId = mutation.mutationId,
                        status = MutationStatus.Applied,
                        revision = 6,
                    )
                },
            )
        }
        factory.apiForUrl = { api }

        assertEquals(SyncResult.Success(pulled = 1, pushed = 1), engine.sync())

        val pushed = json.decodeFromJsonElement<TrackPayload>(
            api.pushes.single().single().payload!!,
        )
        assertTrue(pushed.favourite)
        assertTrue(tracks.storedById.getValue(remoteId).favourite)
    }

    @Test
    fun youtubeIdIsPushedAndAppliedFromTheServer() = runBlocking {
        val localId = UUID.randomUUID().toString()
        tracks.storedById[localId] = trackEntity(id = localId, title = "Local Download")
            .copy(updatedAt = 100, baseRevision = 0, youtubeId = "local-youtube-id")
        val remoteId = UUID.randomUUID().toString()
        val remotePayload = mutations.trackPayload(
            trackEntity(id = remoteId, title = "Remote Download").copy(
                blobHash = "d".repeat(64),
                dirty = false,
                youtubeId = "remote-youtube-id",
            ),
        )
        val api = FakeSyncApi(
            pullHandler = { _, _ ->
                PullResponse(
                    changes = listOf(
                        Change(
                            entityType = EntityType.Track,
                            entityId = remoteId,
                            revision = 5,
                            track = remotePayload,
                        ),
                    ),
                    nextCursor = 5,
                    hasMore = false,
                )
            },
        )
        api.pushHandler = { batch ->
            PushResponse(
                batch.map { mutation ->
                    MutationResult(
                        mutationId = mutation.mutationId,
                        status = MutationStatus.Applied,
                        revision = 6,
                    )
                },
            )
        }
        factory.apiForUrl = { api }

        assertEquals(SyncResult.Success(pulled = 1, pushed = 1), engine.sync())

        val pushed = json.decodeFromJsonElement<TrackPayload>(
            api.pushes.single().single().payload!!,
        )
        assertEquals("local-youtube-id", pushed.youtubeId)
        assertEquals("remote-youtube-id", tracks.storedById.getValue(remoteId).youtubeId)
    }

    @Test
    fun conflictIsStoredAndTheLocalRowStaysDirty() = runBlocking {
        val localId = UUID.randomUUID().toString()
        tracks.storedById[localId] = trackEntity(id = localId, title = "Local")
            .copy(updatedAt = 100, baseRevision = 2)
        val api = FakeSyncApi()
        api.pushHandler = { batch ->
            val server = mutations.trackPayload(
                trackEntity(id = localId, title = "Server").copy(dirty = false),
            )
            PushResponse(
                batch.map { mutation ->
                    MutationResult(
                        mutationId = mutation.mutationId,
                        status = MutationStatus.Conflict,
                        revision = 9,
                        current = Change(
                            entityType = EntityType.Track,
                            entityId = localId,
                            revision = 9,
                            track = server,
                        ),
                    )
                },
            )
        }
        factory.apiForUrl = { api }

        val result = engine.sync()

        assertEquals(SyncResult.Partial(conflicts = 1, error = null), result)
        val conflict = conflicts.rows.values.single()
        assertEquals("track", conflict.entityType)
        assertTrue(conflict.mineJson.contains("Local"))
        assertTrue(conflict.serverJson.contains("Server"))
        assertEquals(9L, conflict.serverRevision)
        assertEquals(2L, conflict.baseRevision)
        assertTrue(tracks.storedById.getValue(localId).dirty)
        assertEquals(2L, tracks.storedById.getValue(localId).baseRevision)

        val resultAgain = engine.sync()

        assertEquals(SyncResult.Success(pulled = 0, pushed = 0), resultAgain)
        assertEquals(1, api.pushes.size)
    }

    @Test
    fun cursorAdvancesOnlyAfterASuccessfulPullPage() = runBlocking {
        val remoteId = UUID.randomUUID().toString()
        val payload = mutations.trackPayload(trackEntity(id = remoteId, title = "Remote"))
        var page = 0
        val api = FakeSyncApi()
        api.pullHandler = { cursor, _ ->
            page++
            if (page == 1) {
                PullResponse(
                    changes = listOf(
                        Change(EntityType.Track, remoteId, revision = 3, track = payload),
                    ),
                    nextCursor = 3,
                    hasMore = true,
                )
            } else {
                assertEquals(3L, cursor)
                throw SyncException(SyncError.Network("connection lost"))
            }
        }
        factory.apiForUrl = { api }

        val result = engine.sync()

        assertTrue(result is SyncResult.Failure)
        assertEquals(3L, state.snapshot().cursor)
        assertEquals(3L, tracks.storedById.getValue(remoteId).baseRevision)
        assertFalse(tracks.storedById.getValue(remoteId).dirty)
    }

    @Test
    fun tokenRevokedStopsAutomaticSyncUntilANewTokenIsSaved() = runBlocking {
        val api = FakeSyncApi()
        api.pullHandler = { _, _ -> throw SyncException(SyncError.TokenRevoked) }
        factory.apiForUrl = { api }

        val first = engine.sync()
        assertEquals(SyncResult.Failure(SyncError.TokenRevoked), first)
        assertTrue(configs.authRevoked.first())
        assertEquals(1, factory.requestedUrls.size)

        val second = engine.sync()
        assertEquals(SyncResult.Failure(SyncError.TokenRevoked), second)
        assertEquals(1, factory.requestedUrls.size)

        configs.save(
            ServerConfig("server-1", "Home", listOf(firstUrl), "Pixel"),
            "new-token",
        )
        assertFalse(configs.authRevoked.first())

        api.pullHandler = { cursor, _ -> PullResponse(emptyList(), cursor, false) }
        val third = engine.sync()

        assertEquals(SyncResult.Success(0, 0), third)
        assertEquals(2, factory.requestedUrls.size)
    }

    @Test
    fun failsOverToTheNextUrlAndSticksToIt() = runBlocking {
        val failing = FakeSyncApi()
        failing.pullHandler = { _, _ -> throw SyncException(SyncError.Network("unreachable")) }
        val working = FakeSyncApi()
        factory.apiForUrl = { url ->
            if (url == firstUrl) failing else working
        }

        val first = engine.sync()

        assertEquals(SyncResult.Success(0, 0), first)
        assertEquals(listOf(firstUrl, secondUrl), factory.requestedUrls)
        assertEquals(secondUrl, selector.lastWorking.first())

        val second = engine.sync()

        assertEquals(SyncResult.Success(0, 0), second)
        assertEquals(listOf(firstUrl, secondUrl, secondUrl), factory.requestedUrls)

        now += ServerUrlSelector.RETEST_INTERVAL_MS + 1
        engine.sync()

        assertEquals(
            listOf(firstUrl, secondUrl, secondUrl, firstUrl, secondUrl),
            factory.requestedUrls,
        )
    }
}
