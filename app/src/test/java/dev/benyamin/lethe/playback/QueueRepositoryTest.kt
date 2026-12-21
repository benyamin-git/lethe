package dev.benyamin.lethe.playback

import androidx.paging.PagingSource
import dev.benyamin.lethe.data.db.dao.AlbumSummaryRow
import dev.benyamin.lethe.data.db.dao.ArtistSummaryRow
import dev.benyamin.lethe.data.db.dao.GenreSummaryRow
import dev.benyamin.lethe.data.db.dao.QueueDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.dao.TrackRecord
import dev.benyamin.lethe.data.db.entity.PlayerStateEntity
import dev.benyamin.lethe.data.db.entity.QueueItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class QueueRepositoryTest {

    private lateinit var queueDao: FakeQueueDao
    private lateinit var trackDao: FakeTrackDao
    private lateinit var queueRepository: QueueRepository
    private lateinit var playerStateRepository: PlayerStateRepository

    private val clock = Clock { 42L }

    @Before
    fun setUp() {
        queueDao = FakeQueueDao()
        trackDao = FakeTrackDao()
        queueRepository = QueueRepository(queueDao, trackDao, clock)
        playerStateRepository = PlayerStateRepository(queueDao, clock)

        listOf("a", "b", "c").forEach { id -> trackDao.tracks[id] = trackEntity(id) }
    }

    @Test
    fun replaceStoresQueueInRequestedOrder() = runBlocking {
        val entries = queueRepository.replace(listOf("b", "a", "c"))

        assertEquals(listOf("b", "a", "c"), entries.map { it.track.id })
        assertEquals(listOf(0, 1, 2), entries.map { it.item.originalPosition })
        assertEquals(listOf(0, 1, 2), entries.map { it.item.shufflePosition })
        assertTrue(entries.all { it.item.addedAt == 42L })
        assertEquals(listOf("b", "a", "c"), queueDao.getItems().map { it.trackId })
    }

    @Test
    fun replaceClearsThePreviousQueue() = runBlocking {
        queueRepository.replace(listOf("a", "b"))
        val entries = queueRepository.replace(listOf("c"))

        assertEquals(1, entries.size)
        assertEquals("c", entries.single().track.id)
        assertEquals(1, queueDao.getItems().size)
    }

    @Test
    fun entriesKeepQueueOrderAndSkipMissingTracks() = runBlocking {
        queueRepository.replace(listOf("a", "b", "c"))
        trackDao.tracks.remove("b")

        val entries = queueRepository.entries()

        assertEquals(listOf("a", "c"), entries.map { it.track.id })
        assertEquals(
            listOf("a", "b", "c"),
            queueDao.getItems().map { it.trackId },
        )
    }

    @Test
    fun observeEntriesEmitsQueueOrder() = runBlocking {
        queueRepository.replace(listOf("c", "a"))

        val entries = queueRepository.observeEntries().first()

        assertEquals(listOf("c", "a"), entries.map { it.track.id })
        assertEquals(listOf(0, 1), entries.map { it.item.originalPosition })
    }

    @Test
    fun observeEntriesEmitsAfterAFavouriteChanges() = runBlocking {
        queueRepository.replace(listOf("a"))
        val firstSeen = CompletableDeferred<Unit>()

        val states = withTimeout(5_000) {
            coroutineScope {
                val collecting = async(Dispatchers.Unconfined) {
                    queueRepository.observeEntries()
                        .onEach {
                            if (!firstSeen.isCompleted) {
                                firstSeen.complete(Unit)
                            }
                        }
                        .take(2)
                        .toList()
                }
                firstSeen.await()
                trackDao.setFavourite("a", true, 42L)
                collecting.await().map { entries ->
                    entries.single().track.favourite
                }
            }
        }

        assertEquals(listOf(false, true), states)
    }

    @Test
    fun removeItemRenumbersTheRemainingEntries() = runBlocking {
        queueRepository.replace(listOf("a", "b", "c"))
        val middle = queueRepository.entries().first { entry -> entry.track.id == "b" }

        queueRepository.removeItem(middle.item.id)

        val entries = queueRepository.entries()
        assertEquals(listOf("a", "c"), entries.map { entry -> entry.track.id })
        assertEquals(listOf(0, 1), entries.map { entry -> entry.item.originalPosition })
        assertEquals(listOf(0, 1), entries.map { entry -> entry.item.shufflePosition })
    }

    @Test
    fun moveItemReordersEveryPosition() = runBlocking {
        queueRepository.replace(listOf("a", "b", "c"))

        queueRepository.moveItem(fromIndex = 2, toIndex = 0)

        val entries = queueRepository.entries()
        assertEquals(listOf("c", "a", "b"), entries.map { entry -> entry.track.id })
        assertEquals(listOf(0, 1, 2), entries.map { entry -> entry.item.originalPosition })
        assertEquals(listOf(0, 1, 2), entries.map { entry -> entry.item.shufflePosition })
    }

    @Test
    fun moveItemIgnoresOutOfBoundsIndices() = runBlocking {
        queueRepository.replace(listOf("a", "b", "c"))

        queueRepository.moveItem(fromIndex = 5, toIndex = 0)

        assertEquals(
            listOf("a", "b", "c"),
            queueRepository.entries().map { entry -> entry.track.id },
        )
    }

    @Test
    fun moveItemUnderShuffleKeepsTheOriginalOrder() = runBlocking {
        queueRepository.replace(listOf("b", "a", "c"))
        setPlayOrder(listOf("c", "a", "b"))

        queueRepository.moveItem(fromIndex = 0, toIndex = 2, shuffle = true)

        assertEquals(
            listOf("a", "b", "c"),
            queueRepository.playbackEntries().map { entry -> entry.track.id },
        )
        assertEquals(
            listOf("b", "a", "c"),
            queueRepository.entries().map { entry -> entry.track.id },
        )
        assertEquals(
            mapOf("b" to 0, "a" to 1, "c" to 2),
            queueRepository.entries().associate { entry ->
                entry.track.id to entry.item.originalPosition
            },
        )
    }

    @Test
    fun removeItemUnderShuffleClosesBothOrders() = runBlocking {
        queueRepository.replace(listOf("a", "b", "c"))
        setPlayOrder(listOf("c", "b", "a"))
        val removed = queueRepository.entries().first { entry -> entry.track.id == "a" }

        queueRepository.removeItem(removed.item.id)

        assertEquals(
            listOf("c", "b"),
            queueRepository.playbackEntries().map { entry -> entry.track.id },
        )
        assertEquals(
            listOf("b", "c"),
            queueRepository.entries().map { entry -> entry.track.id },
        )
    }

    @Test
    fun clearRemovesEveryEntry() = runBlocking {
        queueRepository.replace(listOf("a", "b", "c"))

        queueRepository.clear()

        assertEquals(emptyList<QueueEntry>(), queueRepository.entries())
        assertEquals(emptyList<QueueItemEntity>(), queueDao.getItems())
    }

    @Test
    fun playerStateRoundTrips() = runBlocking {
        playerStateRepository.save(
            currentItemId = "b",
            positionMs = 12_345L,
            shuffle = true,
            repeat = RepeatMode.One,
        )

        val restored = playerStateRepository.restore()

        assertNotNull(restored)
        assertEquals("b", restored?.currentItemId)
        assertEquals(12_345L, restored?.positionMs)
        assertTrue(restored?.shuffle == true)
        assertEquals(RepeatMode.One, restored?.repeat)
        assertEquals(42L, queueDao.playerState?.updatedAt)
    }

    @Test
    fun missingPlayerStateRestoresAsNull() = runBlocking {
        assertNull(playerStateRepository.restore())
    }

    private suspend fun setPlayOrder(order: List<String>) {
        val items = queueDao.getItems().associateBy { item -> item.trackId }
        queueDao.upsertAll(
            order.mapIndexed { index, id ->
                items.getValue(id).copy(shufflePosition = index)
            },
        )
    }

    private fun trackEntity(id: String) = TrackEntity(        id = id,
        title = "Title $id",
        artist = "Artist",
        album = "Album",
        albumArtist = "Artist",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = null,
        composer = null,
        comment = null,
        durationMs = 1_000L,
        format = "mp3",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 320_000,
        relativePath = "$id.mp3",
        filePath = "/tmp/$id.mp3",
        fileSize = 1L,
        blobHash = id.padStart(64, '0'),
        artworkHash = null,
        importedAt = 1L,
        addedAt = 1L,
        updatedAt = 1L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )
}

internal class FakeQueueDao : QueueDao {

    private val items = linkedMapOf<String, QueueItemEntity>()
    var playerState: PlayerStateEntity? = null

    override fun observeItems(): Flow<List<QueueItemEntity>> =
        flowOf(items.values.sortedBy { it.originalPosition })

    override suspend fun getItems(): List<QueueItemEntity> =
        items.values.sortedBy { it.originalPosition }

    override suspend fun upsert(item: QueueItemEntity) {
        items[item.id] = item
    }

    override suspend fun upsertAll(items: List<QueueItemEntity>) {
        items.forEach { item -> this.items[item.id] = item }
    }

    override suspend fun getPlayerState(): PlayerStateEntity? = playerState

    override suspend fun upsertPlayerState(state: PlayerStateEntity) {
        playerState = state
    }

    override suspend fun clear() {
        items.clear()
    }

    override suspend fun deleteItem(itemId: String) {
        items.remove(itemId)
    }

    override suspend fun updatePosition(id: String, originalPosition: Int, shufflePosition: Int) {
        items[id]?.let { item ->
            items[id] = item.copy(
                originalPosition = originalPosition,
                shufflePosition = shufflePosition,
            )
        }
    }
}

internal class FakeTrackDao : TrackDao {

    val tracks = linkedMapOf<String, TrackEntity>()
    val favouriteIds = MutableStateFlow<List<String>>(emptyList())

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

    override fun observeFavouriteIds(): Flow<List<String>> = favouriteIds

    override suspend fun setFavourite(id: String, favourite: Boolean, updatedAt: Long) {
        tracks[id]?.takeIf { track -> track.deletedAt == null }?.let { track ->
            tracks[id] = track.copy(
                favourite = favourite,
                updatedAt = updatedAt,
                dirty = true,
            )
            favouriteIds.value = tracks.values
                .filter { row -> row.favourite && row.deletedAt == null }
                .map { row -> row.id }
        }
    }

    override fun observeCount(): Flow<Int> = flowOf(tracks.size)

    override fun observeLibrarySize(): Flow<Long> =
        flowOf(tracks.values.sumOf { it.fileSize })

    override suspend fun getAnyByBlobHash(hash: String): TrackEntity? =
        tracks.values.firstOrNull { it.blobHash == hash && it.deletedAt == null }

    override suspend fun getLiveYouTubeIds(): List<String> =
        tracks.values
            .filter { track -> track.deletedAt == null && track.youtubeId != null }
            .mapNotNull { track -> track.youtubeId }

    override suspend fun getLiveByYouTubeId(youtubeId: String): TrackEntity? =
        tracks.values.firstOrNull { track ->
            track.deletedAt == null && track.youtubeId == youtubeId
        }

    override suspend fun countLiveByBlobHash(hash: String): Int =
        tracks.values.count { track -> track.blobHash == hash && track.deletedAt == null }

    override suspend fun getPendingDownloads(): List<TrackEntity> =
        tracks.values.filter { track -> track.downloadHash != null && track.deletedAt == null }

    override suspend fun getByIds(ids: List<String>): List<TrackEntity> =
        ids.mapNotNull { tracks[it] }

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
