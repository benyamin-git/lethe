package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.FakeDownloadDao
import dev.benyamin.lethe.data.FakePlayEventDao
import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.dao.BlobTrashDao
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.sync.EntityType
import dev.benyamin.lethe.data.sync.MergePayload
import dev.benyamin.lethe.data.sync.Mutation
import dev.benyamin.lethe.data.sync.MutationOp
import dev.benyamin.lethe.data.sync.MutationPusher
import dev.benyamin.lethe.data.sync.MutationResult
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.PushOutcome
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.TrackPayload
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeManagerTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val clock = Clock { NOW }
    private val tracks = FakeTrackDao()
    private val downloads = FakeDownloadDao()
    private val playlists = FakePlaylistDao()
    private val events = FakePlayEventDao()
    private val trash = FakeBlobTrashDao()

    @Test
    fun mergeTakesMetadataFromLoserAndAudioFromSurvivor(): Unit = runBlocking {
        val pusher = RecordingPusher()
        seedPair()
        downloads.upsert(downloadHistory(LOSER_ID))

        val result = manager(pusher).merge(
            MergeChoice(
                survivorId = SURVIVOR_ID,
                loserId = LOSER_ID,
                keepMetadataFrom = MergeSide.Loser,
                keepBlobFrom = MergeSide.Survivor,
            ),
        )

        assertEquals(MergeResult.Success(SURVIVOR_ID, 11L), result)
        val pushed = pusher.pushed.single()
        assertEquals(MutationOp.Merge, pushed.op)
        assertEquals(EntityType.Track, pushed.entityType)
        assertEquals(SURVIVOR_ID, pushed.entityId)
        assertEquals(3L, pushed.baseRevision)
        val payload = json.decodeFromJsonElement<MergePayload>(pushed.payload!!)
        assertEquals(LOSER_ID, payload.loserId)
        assertEquals(5L, payload.loserRevision)
        assertEquals("Loser Title", payload.track.title)
        assertEquals("Lossy", payload.track.artist)
        assertEquals("survivor-blob", payload.track.blobHash)
        assertEquals(111L, payload.track.fileSize)
        assertEquals("survivor-yt", payload.track.youtubeId)

        val survivor = tracks.storedById.getValue(SURVIVOR_ID)
        assertEquals("Loser Title", survivor.title)
        assertEquals("Lossy", survivor.artist)
        assertEquals("survivor-blob", survivor.blobHash)
        assertEquals("survivor-yt", survivor.youtubeId)
        assertEquals(SURVIVOR_ID, survivor.id)
        assertEquals(11L, survivor.baseRevision)
        assertFalse(survivor.dirty)
        assertNull(survivor.downloadHash)

        val loser = tracks.storedById.getValue(LOSER_ID)
        assertEquals(NOW, loser.deletedAt)
        assertFalse(loser.dirty)
        assertTrue(downloads.items.isEmpty())

        assertEquals(
            listOf(SURVIVOR_ID, SURVIVOR_ID),
            playlists.getItems(PLAYLIST_ID).map { item -> item.trackId },
        )
        assertEquals(
            SURVIVOR_ID,
            events.events.single().trackId,
        )
        assertEquals(listOf("loser-blob"), trash.inserted.map { row -> row.hash })
    }

    @Test
    fun mergeCarriesLoserYoutubeIdWhenSurvivorHasNone(): Unit = runBlocking {
        val pusher = RecordingPusher()
        seedPair()
        tracks.upsert(tracks.storedById.getValue(SURVIVOR_ID).copy(youtubeId = null))

        val result = manager(pusher).merge(
            MergeChoice(
                survivorId = SURVIVOR_ID,
                loserId = LOSER_ID,
                keepMetadataFrom = MergeSide.Survivor,
                keepBlobFrom = MergeSide.Survivor,
            ),
        )

        assertEquals(MergeResult.Success(SURVIVOR_ID, 11L), result)
        val payload = json.decodeFromJsonElement<MergePayload>(pusher.pushed.single().payload!!)
        assertEquals("loser-yt", payload.track.youtubeId)
        assertEquals("loser-yt", tracks.storedById.getValue(SURVIVOR_ID).youtubeId)
    }

    @Test
    fun mergeTakingLoserAudioTrashesSurvivorAudioOnlyWhenUnreferenced(): Unit = runBlocking {
        val pusher = RecordingPusher()
        seedPair()
        tracks.upsert(trackEntity(id = "keep-reference").copy(blobHash = "survivor-blob"))

        val result = manager(pusher).merge(
            MergeChoice(
                survivorId = SURVIVOR_ID,
                loserId = LOSER_ID,
                keepMetadataFrom = MergeSide.Survivor,
                keepBlobFrom = MergeSide.Loser,
            ),
        )

        assertEquals(MergeResult.Success(SURVIVOR_ID, 11L), result)
        assertEquals("loser-blob", tracks.storedById.getValue(SURVIVOR_ID).blobHash)
        assertTrue(
            "shared survivor audio must not be trashed",
            trash.inserted.isEmpty(),
        )
    }

    @Test
    fun mergeTrashesTheOtherAudioOnceNoLiveTrackUsesIt(): Unit = runBlocking {
        val pusher = RecordingPusher()
        seedPair()

        manager(pusher).merge(
            MergeChoice(
                survivorId = SURVIVOR_ID,
                loserId = LOSER_ID,
                keepMetadataFrom = MergeSide.Survivor,
                keepBlobFrom = MergeSide.Loser,
            ),
        )

        assertEquals(listOf("survivor-blob"), trash.inserted.map { row -> row.hash })
        assertEquals(
            BlobTrashReason.Delete,
            trash.inserted.single().reason,
        )
    }

    @Test
    fun conflictLeavesBothTracksAndPlaylistsUntouched(): Unit = runBlocking {
        val pusher = RecordingPusher(
            respond = { mutation ->
                MutationResult(
                    mutationId = mutation.mutationId,
                    status = MutationStatus.Conflict,
                    revision = 12L,
                )
            },
        )
        seedPair()

        val result = manager(pusher).merge(
            MergeChoice(
                survivorId = SURVIVOR_ID,
                loserId = LOSER_ID,
                keepMetadataFrom = MergeSide.Loser,
                keepBlobFrom = MergeSide.Loser,
            ),
        )

        assertEquals(MergeResult.Conflict, result)
        assertEquals("Survivor Title", tracks.storedById.getValue(SURVIVOR_ID).title)
        assertNull(tracks.storedById.getValue(LOSER_ID).deletedAt)
        assertEquals(
            listOf(SURVIVOR_ID, LOSER_ID),
            playlists.getItems(PLAYLIST_ID).map { item -> item.trackId },
        )
        assertEquals(LOSER_ID, events.events.single().trackId)
        assertTrue(trash.inserted.isEmpty())
    }

    @Test
    fun unsyncedTrackIsNotMerged(): Unit = runBlocking {
        val pusher = RecordingPusher()
        seedPair()
        tracks.upsert(tracks.storedById.getValue(SURVIVOR_ID).copy(baseRevision = null))

        val result = manager(pusher).merge(
            MergeChoice(
                survivorId = SURVIVOR_ID,
                loserId = LOSER_ID,
                keepMetadataFrom = MergeSide.Survivor,
                keepBlobFrom = MergeSide.Survivor,
            ),
        )

        assertEquals(MergeResult.NotSynced, result)
        assertTrue(pusher.pushed.isEmpty())
        assertEquals("Survivor Title", tracks.storedById.getValue(SURVIVOR_ID).title)
        assertNull(tracks.storedById.getValue(LOSER_ID).deletedAt)
    }

    @Test
    fun transportFailureLeavesBothTracksUntouched(): Unit = runBlocking {
        val pusher = RecordingPusher(failure = SyncError.Network("offline"))
        seedPair()

        val result = manager(pusher).merge(
            MergeChoice(
                survivorId = SURVIVOR_ID,
                loserId = LOSER_ID,
                keepMetadataFrom = MergeSide.Survivor,
                keepBlobFrom = MergeSide.Survivor,
            ),
        )

        assertEquals(MergeResult.Failure(SyncError.Network("offline")), result)
        assertEquals("Survivor Title", tracks.storedById.getValue(SURVIVOR_ID).title)
        assertNull(tracks.storedById.getValue(LOSER_ID).deletedAt)
        assertTrue(trash.inserted.isEmpty())
    }

    @Test
    fun mergingTheSamePairTwiceIsANoOpAfterSuccess(): Unit = runBlocking {
        val pusher = RecordingPusher()
        seedPair()
        val manager = manager(pusher)
        val choice = MergeChoice(
            survivorId = SURVIVOR_ID,
            loserId = LOSER_ID,
            keepMetadataFrom = MergeSide.Survivor,
            keepBlobFrom = MergeSide.Survivor,
        )

        assertEquals(MergeResult.Success(SURVIVOR_ID, 11L), manager.merge(choice))
        assertEquals(MergeResult.Missing, manager.merge(choice))

        assertEquals(1, pusher.pushed.size)
    }

    @Test
    fun missingOrDeletedTracksAreRejected(): Unit = runBlocking {
        val pusher = RecordingPusher()
        seedPair()
        tracks.upsert(
            tracks.storedById.getValue(LOSER_ID).copy(deletedAt = NOW - 1),
        )

        val result = manager(pusher).merge(
            MergeChoice(
                survivorId = SURVIVOR_ID,
                loserId = LOSER_ID,
                keepMetadataFrom = MergeSide.Survivor,
                keepBlobFrom = MergeSide.Survivor,
            ),
        )

        assertEquals(MergeResult.Missing, result)
        assertTrue(pusher.pushed.isEmpty())
    }

    private suspend fun seedPair() {
        tracks.upsert(
            trackEntity(id = SURVIVOR_ID, title = "Survivor Title", artist = "Artist")
                .copy(
                    baseRevision = 3L,
                    dirty = false,
                    blobHash = "survivor-blob",
                    fileSize = 111L,
                    filePath = "/music/survivor.flac",
                    relativePath = "Root/survivor.flac",
                    format = "flac",
                    durationMs = 200_000L,
                    youtubeId = "survivor-yt",
                ),
        )
        tracks.upsert(
            trackEntity(id = LOSER_ID, title = "Loser Title", artist = "Lossy")
                .copy(
                    baseRevision = 5L,
                    dirty = false,
                    blobHash = "loser-blob",
                    fileSize = 222L,
                    filePath = "/music/loser.mp3",
                    relativePath = "Root/loser.mp3",
                    format = "mp3",
                    durationMs = 180_000L,
                    youtubeId = "loser-yt",
                ),
        )
        playlists.items[PLAYLIST_ID] = mutableListOf(
            PlaylistItemEntity(
                id = "item-survivor",
                playlistId = PLAYLIST_ID,
                trackId = SURVIVOR_ID,
                position = 1.0,
                addedAt = NOW - 10,
            ),
            PlaylistItemEntity(
                id = "item-loser",
                playlistId = PLAYLIST_ID,
                trackId = LOSER_ID,
                position = 2.0,
                addedAt = NOW - 9,
            ),
        )
        events.events += event(id = "event-1", trackId = LOSER_ID)
    }

    private fun event(id: String, trackId: String) = PlayEventEntity(
        id = id,
        trackId = trackId,
        deviceId = "device-1",
        playedAtUtc = NOW - 20,
        offsetMinutes = 0,
        durationMs = 200_000L,
        listenedMs = 200_000L,
        completed = true,
        skipped = false,
        titleSnapshot = "Loser Title",
        artistSnapshot = "Lossy",
        albumSnapshot = "Album",
        genreSnapshot = null,
        artworkHashSnapshot = null,
        createdAt = NOW - 20,
        synced = true,
    )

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

    private fun manager(pusher: MutationPusher) = MergeManager(
        trackDao = tracks,
        playlistDao = playlists,
        playEventDao = events,
        blobTrashDao = trash,
        pusher = pusher,
        json = json,
        clock = clock,
        downloadDao = downloads,
    )

    private class RecordingPusher(
        private val failure: SyncError? = null,
        private val respond: (Mutation) -> MutationResult = { mutation ->
            MutationResult(
                mutationId = mutation.mutationId,
                status = MutationStatus.Applied,
                revision = 11L,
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

    private class FakeBlobTrashDao : BlobTrashDao {
        val inserted = mutableListOf<BlobTrashEntity>()

        override suspend fun pending(): List<BlobTrashEntity> =
            inserted.filter { row -> !row.published }

        override suspend fun insert(trash: BlobTrashEntity) {
            inserted.removeAll { row -> row.hash == trash.hash }
            inserted += trash
        }

        override suspend fun insertAll(trash: List<BlobTrashEntity>) {
            trash.forEach { row -> insert(row) }
        }

        override suspend fun markPublished(hash: String) {
            val index = inserted.indexOfFirst { row -> row.hash == hash }
            if (index >= 0) {
                inserted[index] = inserted[index].copy(published = true)
            }
        }

        override suspend fun delete(hash: String) {
            inserted.removeAll { row -> row.hash == hash }
        }

        override suspend fun deleteAll() {
            inserted.clear()
        }
    }

    private companion object {
        const val NOW = 5_000L
        const val SURVIVOR_ID = "survivor"
        const val LOSER_ID = "loser"
        const val PLAYLIST_ID = "playlist-1"
    }
}
