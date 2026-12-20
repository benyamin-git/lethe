package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.FakeBlobTrashDao
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.Test

class ConflictResolverTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val clock = Clock { NOW }
    private val conflicts = FakeConflictDao()
    private val tracks = FakeTrackDao()
    private val playlists = FakePlaylistDao()
    private val trash = FakeBlobTrashDao()
    private val storage = object : LibraryStorage {
        private val root = File("build/tmp/conflict-resolver-test").apply { mkdirs() }

        override val musicDir: File = root
        override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

        override fun fileFor(relativePath: String): File = File(root, relativePath)

        override fun artworkFile(hash: String): File = File(artworkDir, hash)
    }
    private val deletion = TrackDeletion(
        trackDao = tracks,
        playlistDao = playlists,
        blobTrashDao = trash,
        storage = storage,
        folderIndexer = FolderIndexer(tracks, FakeFolderDao()),
        clock = clock,
    )

    private val mine = TrackPayload(
        title = "Local Title",
        artist = "Local Artist",
        album = "Album",
        albumArtist = "Local Artist",
        year = 2020,
        trackNo = 3,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/local.flac",
        fileSize = 1_000,
        blobHash = "local-blob",
        artworkHash = "local-art",
        favourite = true,
        youtubeId = "local-youtube",
    )

    private val server = mine.copy(
        title = "Server Title",
        artist = "Server Artist",
        albumArtist = "Server Artist",
        comment = "From the server",
        durationMs = 200_000,
        fileSize = 2_000,
        blobHash = "server-blob",
        artworkHash = "server-art",
        favourite = false,
        youtubeId = "server-youtube",
    )

    @Test
    fun perFieldChoiceMergesOnlyServerFields(): Unit = runBlocking {
        val pusher = RecordingPusher()
        resolver(pusher).also { resolver ->
            conflicts.insert(conflict())
            tracks.upsert(trackEntity(id = TRACK_ID, title = "Local Title"))

            val result = resolver.resolve(
                CONFLICT_ID,
                Resolution.PerField(
                    mapOf(
                        "artist" to FieldChoice.Server,
                        "blobHash" to FieldChoice.Server,
                        "favourite" to FieldChoice.Server,
                    ),
                ),
            )

            assertEquals(ResolutionResult.Resolved, result)
            val pushed = pusher.pushed.single()
            assertEquals(MutationOp.Upsert, pushed.op)
            assertEquals(9L, pushed.baseRevision)
            val payload = json.decodeFromJsonElement<TrackPayload>(pushed.payload!!)
            assertEquals("Local Title", payload.title)
            assertEquals("Server Artist", payload.artist)
            assertEquals("server-blob", payload.blobHash)
            assertEquals(200_000L, payload.durationMs)
            assertFalse(payload.favourite)
            assertEquals("local-youtube", payload.youtubeId)

            val stored = tracks.storedById.getValue(TRACK_ID)
            assertEquals("Local Title", stored.title)
            assertEquals("server-blob", stored.downloadHash)
            assertEquals("blob-track-1", stored.blobHash)
            assertFalse(stored.favourite)
            assertEquals("local-youtube", stored.youtubeId)
            assertEquals(10L, stored.baseRevision)
            assertTrue(conflicts.rows.isEmpty())
        }
    }

    @Test
    fun keepingServerAppliesItWithoutPushing(): Unit = runBlocking {
        val pusher = RecordingPusher()
        resolver(pusher).also { resolver ->
            conflicts.insert(conflict())
            tracks.upsert(trackEntity(id = TRACK_ID, title = "Local Title"))

            val result = resolver.resolve(CONFLICT_ID, Resolution.KeepAllServer)

            assertEquals(ResolutionResult.Resolved, result)
            assertTrue(pusher.pushed.isEmpty())
            val stored = tracks.storedById.getValue(TRACK_ID)
            assertEquals("Server Title", stored.title)
            assertEquals("server-blob", stored.downloadHash)
            assertEquals("blob-track-1", stored.blobHash)
            assertEquals("/music/track-1.flac", stored.filePath)
            assertEquals("server-youtube", stored.youtubeId)
            assertEquals(9L, stored.baseRevision)
            assertTrue(conflicts.rows.isEmpty())
        }
    }

    @Test
    fun perFieldChoiceKeepsServerYoutubeIdWhenLocalHasNone(): Unit = runBlocking {
        val pusher = RecordingPusher()
        resolver(pusher).also { resolver ->
            conflicts.insert(
                conflict(
                    payload = json.encodeToJsonElement(mine.copy(youtubeId = null)),
                    serverChange = serverChange(server.copy(youtubeId = "server-youtube")),
                ),
            )
            tracks.upsert(trackEntity(id = TRACK_ID, title = "Local Title"))

            val result = resolver.resolve(CONFLICT_ID, Resolution.PerField(emptyMap()))

            assertEquals(ResolutionResult.Resolved, result)
            val payload = json.decodeFromJsonElement<TrackPayload>(
                pusher.pushed.single().payload!!,
            )
            assertEquals("server-youtube", payload.youtubeId)
            assertEquals(
                "server-youtube",
                tracks.storedById.getValue(TRACK_ID).youtubeId,
            )
            assertTrue(conflicts.rows.isEmpty())
        }
    }

    @Test
    fun serverDeletionWithLocalEditRestoresThenUpsertsMine(): Unit = runBlocking {
        val pusher = RecordingPusher { mutation ->
            MutationResult(
                mutationId = mutation.mutationId,
                status = MutationStatus.Applied,
                revision = if (mutation.op == MutationOp.Restore) 10L else 11L,
            )
        }
        resolver(pusher).also { resolver ->
            conflicts.insert(conflict(serverChange = null, serverRevision = 9L))
            tracks.upsert(trackEntity(id = TRACK_ID, title = "Local Title"))

            val result = resolver.resolve(CONFLICT_ID, Resolution.RestoreTrack)

            assertEquals(ResolutionResult.Resolved, result)
            assertEquals(listOf(MutationOp.Restore, MutationOp.Upsert), pusher.pushed.map { it.op })
            assertEquals(9L, pusher.pushed.first().baseRevision)
            assertEquals(10L, pusher.pushed.last().baseRevision)
            val stored = tracks.storedById.getValue(TRACK_ID)
            assertNull(stored.deletedAt)
            assertEquals("Local Title", stored.title)
            assertEquals(11L, stored.baseRevision)
            assertTrue(conflicts.rows.isEmpty())
        }
    }

    @Test
    fun localDeletionAgainstServerEditDeletesEverywhere(): Unit = runBlocking {
        val pusher = RecordingPusher { mutation ->
            MutationResult(
                mutationId = mutation.mutationId,
                status = MutationStatus.Applied,
                revision = 10L,
            )
        }
        resolver(pusher).also { resolver ->
            conflicts.insert(
                conflict(
                    op = MutationOp.Delete,
                    payload = null,
                    serverChange = serverChange(server),
                ),
            )
            tracks.upsert(trackEntity(id = TRACK_ID, title = "Local Title"))

            val result = resolver.resolve(CONFLICT_ID, Resolution.ConfirmDeletion)

            assertEquals(ResolutionResult.Resolved, result)
            val pushed = pusher.pushed.single()
            assertEquals(MutationOp.Delete, pushed.op)
            assertEquals(9L, pushed.baseRevision)
            val stored = tracks.storedById.getValue(TRACK_ID)
            assertNotNull(stored.deletedAt)
            assertEquals(10L, stored.baseRevision)
            assertTrue(conflicts.rows.isEmpty())
        }
    }

    @Test
    fun playlistOrderChoiceKeepsMineAndTakesServerTracks(): Unit = runBlocking {
        val pusher = RecordingPusher()
        resolver(pusher).also { resolver ->
            val minePlaylist = playlistPayload(
                name = "Mine",
                items = listOf(item("a", "track-a", 1.0), item("b", "track-b", 2.0)),
            )
            val serverPlaylist = playlistPayload(
                name = "Server",
                items = listOf(item("c", "track-c", 1.0)),
            )
            conflicts.insert(
                conflict(
                    entityType = EntityType.Playlist,
                    op = MutationOp.Upsert,
                    payload = json.encodeToJsonElement(minePlaylist),
                    serverChange = Change(
                        entityType = EntityType.Playlist,
                        entityId = PLAYLIST_ID,
                        revision = 9L,
                        playlist = serverPlaylist,
                    ),
                ),
            )
            playlists.playlists[PLAYLIST_ID] = PlaylistEntity(
                id = PLAYLIST_ID,
                name = "Mine",
                description = null,
                createdAt = 1L,
                updatedAt = 1L,
                baseRevision = 2L,
                dirty = true,
                deletedAt = null,
            )

            val result = resolver.resolve(CONFLICT_ID, Resolution.KeepOrder(FieldChoice.Server))

            assertEquals(ResolutionResult.Resolved, result)
            val pushed = pusher.pushed.single()
            val payload = json.decodeFromJsonElement<PlaylistPayload>(pushed.payload!!)
            assertEquals("Mine", payload.name)
            assertEquals(listOf("track-c"), payload.items.map { it -> it.trackId })
            assertEquals(listOf("track-c"), playlists.getItems(PLAYLIST_ID).map { it.trackId })
            assertEquals(10L, playlists.playlists.getValue(PLAYLIST_ID).baseRevision)
            assertTrue(conflicts.rows.isEmpty())
        }
    }

    @Test
    fun stalePushKeepsConflictAndRefreshesServerSide(): Unit = runBlocking {
        val newer = server.copy(title = "Newer Server Title")
        val pusher = RecordingPusher { mutation ->
            MutationResult(
                mutationId = mutation.mutationId,
                status = MutationStatus.Conflict,
                revision = 12L,
                current = serverChange(newer, revision = 12L),
            )
        }
        resolver(pusher).also { resolver ->
            conflicts.insert(conflict())
            tracks.upsert(trackEntity(id = TRACK_ID, title = "Local Title"))

            val result = resolver.resolve(CONFLICT_ID, Resolution.KeepAllMine)

            assertEquals(ResolutionResult.Stale, result)
            val stored = conflicts.rows.getValue(CONFLICT_ID)
            assertEquals(12L, stored.serverRevision)
            assertTrue(stored.serverJson.contains("Newer Server Title"))
            assertEquals("Local Title", tracks.storedById.getValue(TRACK_ID).title)
        }
    }

    @Test
    fun confirmingDeletionRemovesTheLocalFile(): Unit = runBlocking {
        val file = storage.fileFor("Root/track-1.flac")
        file.parentFile?.mkdirs()
        file.writeText("audio")
        val pusher = RecordingPusher { mutation ->
            MutationResult(
                mutationId = mutation.mutationId,
                status = MutationStatus.Applied,
                revision = 10L,
            )
        }
        resolver(pusher).also { resolver ->
            conflicts.insert(
                conflict(
                    op = MutationOp.Delete,
                    payload = null,
                    serverChange = serverChange(server),
                ),
            )
            tracks.upsert(
                trackEntity(id = TRACK_ID, title = "Local Title").copy(
                    relativePath = "Root/track-1.flac",
                    filePath = file.absolutePath,
                ),
            )

            assertEquals(
                ResolutionResult.Resolved,
                resolver.resolve(CONFLICT_ID, Resolution.ConfirmDeletion),
            )

            assertFalse(file.exists())
        }
    }

    @Test
    fun deleteEverywhereAgainstTombstoneClearsWithoutPush(): Unit = runBlocking {
        val pusher = RecordingPusher()
        resolver(pusher).also { resolver ->
            conflicts.insert(
                conflict(
                    op = MutationOp.Delete,
                    payload = null,
                    serverChange = null,
                    serverRevision = 9L,
                ),
            )
            tracks.upsert(trackEntity(id = TRACK_ID, title = "Local Title"))

            val result = resolver.resolve(CONFLICT_ID, Resolution.ConfirmDeletion)

            assertEquals(ResolutionResult.Resolved, result)
            assertTrue(pusher.pushed.isEmpty())
            assertNotNull(tracks.storedById.getValue(TRACK_ID).deletedAt)
            assertTrue(conflicts.rows.isEmpty())
        }
    }

    @Test
    fun failedPushLeavesConflictInPlace(): Unit = runBlocking {
        val pusher = RecordingPusher(
            respond = { mutation ->
                MutationResult(
                    mutationId = mutation.mutationId,
                    status = MutationStatus.Applied,
                    revision = 10L,
                )
            },
            failure = SyncError.Network("offline"),
        )
        resolver(pusher).also { resolver ->
            conflicts.insert(conflict())
            tracks.upsert(trackEntity(id = TRACK_ID, title = "Local Title"))

            val result = resolver.resolve(CONFLICT_ID, Resolution.KeepAllMine)

            assertEquals(ResolutionResult.Failure(SyncError.Network("offline")), result)
            assertTrue(conflicts.rows.containsKey(CONFLICT_ID))
        }
    }

    private fun resolver(pusher: MutationPusher) = ConflictResolver(
        conflictDao = conflicts,
        trackDao = tracks,
        playlistDao = playlists,
        pusher = pusher,
        deletion = deletion,
        mirror = MirrorTrigger {},
        json = json,
        clock = clock,
    )

    private fun conflict(
        entityType: EntityType = EntityType.Track,
        op: MutationOp = MutationOp.Upsert,
        payload: JsonElement? = if (op == MutationOp.Delete) {
            null
        } else {
            json.encodeToJsonElement(mine)
        },
        serverChange: Change? = serverChange(server),
        serverRevision: Long = 9L,
    ): ConflictEntity {
        val entityId = if (entityType == EntityType.Track) TRACK_ID else PLAYLIST_ID
        val mutation = Mutation(
            mutationId = "mine-mutation",
            entityType = entityType,
            entityId = entityId,
            op = op,
            baseRevision = 2L,
            payload = payload,
        )
        return ConflictEntity(
            id = CONFLICT_ID,
            entityType = entityType.wireName,
            entityId = entityId,
            field = null,
            mineJson = json.encodeToString(mutation),
            serverJson = serverChange?.let { change -> json.encodeToString(change) } ?: "null",
            baseRevision = 2L,
            serverRevision = serverRevision,
            createdAt = NOW,
        )
    }

    private fun serverChange(payload: TrackPayload, revision: Long = 9L): Change = Change(
        entityType = EntityType.Track,
        entityId = TRACK_ID,
        revision = revision,
        track = payload,
    )

    private fun playlistPayload(name: String, items: List<PlaylistItemPayload>) =
        PlaylistPayload(name = name, description = null, items = items)

    private fun item(id: String, trackId: String, position: Double) = PlaylistItemPayload(
        id = id,
        trackId = trackId,
        position = position,
    )

    private class RecordingPusher(
        private val failure: SyncError? = null,
        private val respond: (Mutation) -> MutationResult = { mutation ->
            MutationResult(
                mutationId = mutation.mutationId,
                status = MutationStatus.Applied,
                revision = 10L,
            )
        },
    ) : MutationPusher {
        val pushed = mutableListOf<Mutation>()

        override suspend fun push(mutations: List<Mutation>): PushOutcome {
            pushed += mutations
            failure?.let { error -> return PushOutcome.Failure(error) }
            return PushOutcome.Response(mutations.map(respond))
        }
    }

    private companion object {
        const val NOW = 5_000L
        const val CONFLICT_ID = "conflict-1"
        const val TRACK_ID = "track-1"
        const val PLAYLIST_ID = "playlist-1"
    }
}
