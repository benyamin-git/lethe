package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.FakeBlobTrashDao
import dev.benyamin.lethe.data.FakeDownloadDao
import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.sync.EntityType
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.Mutation
import dev.benyamin.lethe.data.sync.MutationOp
import dev.benyamin.lethe.data.sync.MutationPusher
import dev.benyamin.lethe.data.sync.MutationResult
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.PushOutcome
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeleteManagerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private var now = 5_000L
    private val clock = Clock { now }
    private lateinit var storage: DeleteTestStorage
    private lateinit var tracks: FakeTrackDao
    private lateinit var downloads: FakeDownloadDao
    private lateinit var playlists: FakePlaylistDao
    private lateinit var trash: FakeBlobTrashDao
    private lateinit var exclusions: FakeExclusionDao
    private lateinit var deletion: TrackDeletion
    private lateinit var manager: DeleteManager

    private val pushed = mutableListOf<Mutation>()
    private var pushResult: (Mutation) -> MutationResult = { mutation ->
        MutationResult(
            mutationId = mutation.mutationId,
            status = MutationStatus.Applied,
            revision = 9,
        )
    }
    private var pushOutcome: (List<Mutation>) -> PushOutcome = { batch ->
        PushOutcome.Response(batch.map { mutation -> pushResult(mutation) })
    }
    private var mirrorRequests = 0

    @Before
    fun setUp() {
        storage = DeleteTestStorage(temporaryFolder.newFolder("library"))
        tracks = FakeTrackDao()
        downloads = FakeDownloadDao()
        playlists = FakePlaylistDao()
        trash = FakeBlobTrashDao()
        exclusions = FakeExclusionDao()
        deletion = TrackDeletion(
            trackDao = tracks,
            playlistDao = playlists,
            blobTrashDao = trash,
            storage = storage,
            folderIndexer = FolderIndexer(tracks, FakeFolderDao()),
            clock = clock,
            downloadDao = downloads,
        )
        manager = DeleteManager(
            trackDao = tracks,
            playlistDao = playlists,
            exclusions = ExclusionRepository(
                trackDao = tracks,
                exclusionDao = exclusions,
                storage = storage,
                mirror = MirrorTrigger { mirrorRequests++ },
                clock = clock,
            ),
            deletion = deletion,
            pusher = MutationPusher { batch ->
                pushed += batch
                pushOutcome(batch)
            },
            mirror = MirrorTrigger { mirrorRequests++ },
            clock = clock,
        )
    }

    @Test
    fun deviceDeleteAddsAnExclusionAndKeepsTheTrack() = runBlocking {
        val track = seedTrack(baseRevision = 4)
        val file = storage.fileFor(track.relativePath)

        assertEquals(DeleteResult.Deleted, manager.delete(TRACK_ID, DeleteScope.Device))

        assertTrue(file.exists().not())
        assertTrue(exclusions.isExcluded(TRACK_ID))
        val stored = checkNotNull(tracks.getAnyById(TRACK_ID))
        assertNull(stored.deletedAt)
        assertEquals(4L, stored.baseRevision)
        assertEquals("", stored.filePath)
        assertTrue(pushed.isEmpty())
        assertEquals(1, mirrorRequests)
    }

    @Test
    fun deviceDeleteRefusesATrackTheServerDoesNotHave() = runBlocking {
        val track = seedTrack(baseRevision = null, dirty = true)

        assertEquals(
            DeleteResult.NotSynced,
            manager.delete(TRACK_ID, DeleteScope.Device),
        )

        assertTrue(storage.fileFor(track.relativePath).exists())
        assertFalse(exclusions.isExcluded(TRACK_ID))
    }

    @Test
    fun everywhereDeleteTombstonesRemovesPlaylistItemsAndTrashesTheBlob() = runBlocking {
        val track = seedTrack(baseRevision = 4)
        val playlistId = seedPlaylist(track)
        downloads.upsert(downloadHistory(TRACK_ID))
        val file = storage.fileFor(track.relativePath)

        assertEquals(DeleteResult.Deleted, manager.delete(TRACK_ID, DeleteScope.Everywhere))

        assertFalse(file.exists())
        assertTrue(downloads.items.isEmpty())
        assertNull(tracks.getById(TRACK_ID))
        val tombstone = checkNotNull(tracks.getAnyById(TRACK_ID))
        assertNotNull(tombstone.deletedAt)
        assertTrue(tombstone.dirty)
        assertEquals(4L, tombstone.baseRevision)
        assertNull(tombstone.downloadHash)

        assertTrue(playlists.items[playlistId].orEmpty().isEmpty())
        val playlist = checkNotNull(playlists.playlists[playlistId])
        assertTrue(playlist.dirty)
        assertEquals(now, playlist.updatedAt)

        assertEquals(BlobTrashReason.Delete, trash.pending().single().reason)
        assertEquals(track.blobHash, trash.pending().single().hash)

        assertTrue(pushed.isEmpty())
    }

    @Test
    fun everywhereDeleteOfALocalOnlyTrackDropsTheRow() = runBlocking {
        val track = seedTrack(baseRevision = null, dirty = true)
        seedPlaylist(track)
        downloads.upsert(downloadHistory(TRACK_ID))

        assertEquals(DeleteResult.Deleted, manager.delete(TRACK_ID, DeleteScope.Everywhere))

        assertNull(tracks.getAnyById(TRACK_ID))
        assertTrue(downloads.items.isEmpty())
        assertFalse(storage.fileFor(track.relativePath).exists())
        assertTrue(trash.pending().isEmpty())
        assertTrue(pushed.isEmpty())
    }

    @Test
    fun previewCountsLiveTracksAndDistinctPlaylists() = runBlocking {
        val first = seedTrack(baseRevision = 4)
        val second = seedTrack(baseRevision = 2, id = "track-2")
        seedPlaylist(first)
        seedPlaylist(first, id = "playlist-2")
        seedPlaylist(second, id = "playlist-3")

        val preview = manager.preview(listOf(TRACK_ID, "track-2", "missing"))

        assertEquals(2, preview.trackCount)
        assertEquals(3, preview.playlistCount)
        assertTrue(preview.deviceAvailable)
    }

    @Test
    fun previewHidesDeviceDeleteWhenATrackExistsOnlyHere() = runBlocking {
        seedTrack(baseRevision = 4)
        seedTrack(baseRevision = null, dirty = true, id = "track-2")

        val preview = manager.preview(listOf(TRACK_ID, "track-2"))

        assertEquals(2, preview.trackCount)
        assertFalse(preview.deviceAvailable)
    }

    @Test
    fun restoreUndoesAnUnpushedDeleteWithoutPushing() = runBlocking {
        seedTrack(baseRevision = 4)
        manager.delete(TRACK_ID, DeleteScope.Everywhere)
        pushed.clear()

        assertEquals(RestoreResult.Restored, manager.restore(TRACK_ID))

        val restored = checkNotNull(tracks.getAnyById(TRACK_ID))
        assertNull(restored.deletedAt)
        assertTrue(restored.dirty)
        assertEquals(4L, restored.baseRevision)
        assertTrue(pushed.isEmpty())
        assertEquals(1, mirrorRequests)
    }

    @Test
    fun restorePushesAgainstTheDeleteRevisionAndKeepsPlaylistsEmpty() = runBlocking {
        seedTrack(baseRevision = 4)
        val playlistId = seedPlaylist(checkNotNull(tracks.getById(TRACK_ID)))
        manager.delete(TRACK_ID, DeleteScope.Everywhere)
        // A pushed delete leaves a clean tombstone at the delete revision.
        val tombstone = checkNotNull(tracks.getAnyById(TRACK_ID))
        tracks.storedById[TRACK_ID] = tombstone.copy(baseRevision = 7, dirty = false)
        pushed.clear()

        assertEquals(RestoreResult.Restored, manager.restore(TRACK_ID))

        val mutation = pushed.single()
        assertEquals(MutationOp.Restore, mutation.op)
        assertEquals(EntityType.Track, mutation.entityType)
        assertEquals(7L, mutation.baseRevision)
        val restored = checkNotNull(tracks.getAnyById(TRACK_ID))
        assertNull(restored.deletedAt)
        assertFalse(restored.dirty)
        assertEquals(9L, restored.baseRevision)
        assertTrue(playlists.items[playlistId].orEmpty().isEmpty())
        assertEquals(1, mirrorRequests)
    }

    @Test
    fun restoreConflictLeavesTheTombstone() = runBlocking {
        val track = seedTrack(baseRevision = 4)
        tracks.storedById[TRACK_ID] = track.copy(
            deletedAt = 4_000,
            updatedAt = 4_000,
            baseRevision = 7,
            dirty = false,
        )
        pushResult = { mutation ->
            MutationResult(
                mutationId = mutation.mutationId,
                status = MutationStatus.Conflict,
                revision = 8,
            )
        }

        assertEquals(RestoreResult.Conflict, manager.restore(TRACK_ID))

        assertNotNull(checkNotNull(tracks.getAnyById(TRACK_ID)).deletedAt)
        assertEquals(0, mirrorRequests)
    }

    @Test
    fun restoreFailureLeavesTheTombstone() = runBlocking {
        val track = seedTrack(baseRevision = 4)
        tracks.storedById[TRACK_ID] = track.copy(
            deletedAt = 4_000,
            updatedAt = 4_000,
            baseRevision = 7,
            dirty = false,
        )
        pushOutcome = { PushOutcome.Failure(SyncError.Network("offline")) }

        assertEquals(
            RestoreResult.Failure(SyncError.Network("offline")),
            manager.restore(TRACK_ID),
        )

        assertNotNull(checkNotNull(tracks.getAnyById(TRACK_ID)).deletedAt)
        assertEquals(0, mirrorRequests)
    }

    @Test
    fun confirmingAPendingDeleteAdoptsTheServerRevision() = runBlocking {
        seedTrack(baseRevision = 4)
        manager.delete(TRACK_ID, DeleteScope.Everywhere)

        assertFalse(deletion.apply(TRACK_ID, revision = 10, origin = DeletionOrigin.Local))

        val tombstone = checkNotNull(tracks.getAnyById(TRACK_ID))
        assertEquals(10L, tombstone.baseRevision)
        assertFalse(tombstone.dirty)
        assertNotNull(tombstone.deletedAt)
    }

    @Test
    fun aRemoteTombstoneDropsTheFileWithoutDirtyingPlaylists() = runBlocking {
        val track = seedTrack(baseRevision = 4)
        val playlistId = seedPlaylist(track)
        playlists.playlists[playlistId] = checkNotNull(playlists.playlists[playlistId])
            .copy(dirty = false)

        assertTrue(deletion.apply(TRACK_ID, revision = 11, origin = DeletionOrigin.Remote))

        assertFalse(storage.fileFor(track.relativePath).exists())
        val tombstone = checkNotNull(tracks.getAnyById(TRACK_ID))
        assertEquals(11L, tombstone.baseRevision)
        assertFalse(tombstone.dirty)
        assertNotNull(tombstone.deletedAt)
        assertFalse(checkNotNull(playlists.playlists[playlistId]).dirty)
        // Playlist items are replaced by the server's own playlist change.
        assertEquals(1, playlists.items[playlistId].orEmpty().size)
        assertTrue(trash.pending().isEmpty())
    }

    private fun downloadHistory(trackId: String) = DownloadItemEntity(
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
    )

    private fun seedTrack(
        baseRevision: Long?,
        dirty: Boolean = false,
        id: String = TRACK_ID,
    ): TrackEntity {
        val track = trackEntity(id = id).copy(
            relativePath = "Root/$id.flac",
            filePath = storage.fileFor("Root/$id.flac").absolutePath,
            blobHash = "hash-$id",
            fileSize = 8,
            baseRevision = baseRevision,
            dirty = dirty,
            updatedAt = 500,
        )
        storage.fileFor(track.relativePath).apply {
            parentFile?.mkdirs()
            writeBytes("abcdefgh".toByteArray())
        }
        tracks.storedById[track.id] = track
        return track
    }

    private fun seedPlaylist(track: TrackEntity, id: String = PLAYLIST_ID): String {
        playlists.playlists[id] = PlaylistEntity(
            id = id,
            name = "Mix",
            description = null,
            createdAt = 100,
            updatedAt = 100,
            baseRevision = 3,
            dirty = false,
            deletedAt = null,
        )
        val existing = playlists.items[id].orEmpty()
        playlists.items[id] = (existing + PlaylistItemEntity(
            id = "$id-item-${existing.size}",
            playlistId = id,
            trackId = track.id,
            position = existing.size.toDouble() + 1,
            addedAt = 100,
        )).toMutableList()
        return id
    }

    private class DeleteTestStorage(root: File) : LibraryStorage {

        override val musicDir: File = File(root, "music").apply { mkdirs() }
        override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

        override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

        override fun artworkFile(hash: String): File = File(artworkDir, hash)
    }

    private companion object {
        const val TRACK_ID = "track-1"
        const val PLAYLIST_ID = "playlist-1"
    }
}
