package dev.benyamin.lethe.data.playlist

import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlaylistMembershipTest {

    private lateinit var playlistDao: FakePlaylistDao
    private lateinit var repository: PlaylistRepository
    private var now = 1_000L

    @Before
    fun setUp() {
        playlistDao = FakePlaylistDao()
        repository = PlaylistRepository(
            playlistDao = playlistDao,
            trackDao = FakeTrackDao(),
            clock = Clock { now },
        )
    }

    @Test
    fun addTracksAppendsInSelectionOrderAndMarksDirty() = runBlocking {
        val id = repository.create("Mix", "")

        val result = repository.addTracks(id, listOf("b", "a", "c"))

        assertEquals(AddResult(added = 3, duplicates = emptyList()), result)
        assertEquals(
            listOf("b", "a", "c"),
            sortedItems(id).map { item -> item.trackId },
        )
        assertEquals(
            listOf(1.0, 2.0, 3.0),
            sortedItems(id).map { item -> item.position },
        )
        assertTrue(playlistDao.playlists.getValue(id).dirty)
    }

    @Test
    fun duplicateSelectionWarnsAndAddsNothing() = runBlocking {
        val id = repository.create("Mix", "")
        repository.addTracks(id, listOf("a", "b"))
        now = 5_000L

        val result = repository.addTracks(id, listOf("b", "c"))

        assertEquals(0, result.added)
        assertEquals(listOf("b"), result.duplicates)
        assertEquals(listOf("a", "b"), sortedItems(id).map { item -> item.trackId })
        assertEquals(1_000L, playlistDao.playlists.getValue(id).updatedAt)
    }

    @Test
    fun allowingDuplicatesCreatesASecondItemWithANewId() = runBlocking {
        val id = repository.create("Mix", "")
        repository.addTracks(id, listOf("a"))
        val firstId = sortedItems(id).single().id
        now = 5_000L

        val result = repository.addTracks(id, listOf("a"), allowDuplicates = true)

        assertEquals(1, result.added)
        assertEquals(listOf("a"), result.duplicates)
        val items = sortedItems(id)
        assertEquals(listOf("a", "a"), items.map { item -> item.trackId })
        assertNotEquals(firstId, items[1].id)
        assertEquals(5_000L, playlistDao.playlists.getValue(id).updatedAt)
    }

    @Test
    fun repeatedTrackIdsWithinOneRequestAddOnce() = runBlocking {
        val id = repository.create("Mix", "")

        val result = repository.addTracks(id, listOf("a", "a"))

        assertEquals(1, result.added)
        assertEquals(listOf("a"), sortedItems(id).map { item -> item.trackId })
    }

    @Test
    fun keepingRepeatsWritesTheSameTrackTwiceInOrder() = runBlocking {
        val id = repository.create("Saved Queue", "")

        val result = repository.addTracks(
            playlistId = id,
            trackIds = listOf("a", "b", "a"),
            allowDuplicates = true,
            keepRepeats = true,
        )

        assertEquals(3, result.added)
        assertEquals(
            listOf("a", "b", "a"),
            sortedItems(id).map { item -> item.trackId },
        )
    }

    @Test
    fun removingAnItemKeepsTheRestAndMarksDirty() = runBlocking {
        val id = repository.create("Mix", "")
        repository.addTracks(id, listOf("a", "b", "c"))
        val removed = sortedItems(id).first { item -> item.trackId == "b" }
        now = 9_000L

        repository.removeItem(id, removed.id)

        assertEquals(listOf("a", "c"), sortedItems(id).map { item -> item.trackId })
        assertEquals(9_000L, playlistDao.playlists.getValue(id).updatedAt)
        assertTrue(playlistDao.playlists.getValue(id).dirty)
    }

    @Test
    fun reorderToIndexUsesTheMidpointBetweenNeighbours() = runBlocking {
        val id = repository.create("Mix", "")
        repository.addTracks(id, listOf("a", "b", "c"))
        now = 9_000L

        repository.reorderToIndex(id, fromIndex = 2, toIndex = 1)

        val items = sortedItems(id)
        assertEquals(listOf("a", "c", "b"), items.map { item -> item.trackId })
        assertEquals(listOf(1.0, 1.5, 2.0), items.map { item -> item.position })
        assertEquals(9_000L, playlistDao.playlists.getValue(id).updatedAt)
    }

    @Test
    fun reorderToIndexRebalancesWhenTheGapCollapses() = runBlocking {
        val id = repository.create("Mix", "")
        playlistDao.items[id] = mutableListOf(
            item(id, "a", 1.0),
            item(id, "b", 1.0 + 5e-7),
            item(id, "c", 2.0),
        )

        repository.reorderToIndex(id, fromIndex = 2, toIndex = 1)

        val items = sortedItems(id)
        assertEquals(listOf("a", "c", "b"), items.map { item -> item.trackId })
        assertEquals(listOf(1.0, 1.5, 2.0), items.map { item -> item.position })
    }

    @Test
    fun explicitReorderMovesAnItemBeforeTheFirstTrack() = runBlocking {
        val id = repository.create("Mix", "")
        repository.addTracks(id, listOf("a", "b", "c"))
        val second = sortedItems(id).first { item -> item.trackId == "b" }

        repository.reorder(id, second.id, newPosition = 0.5)

        assertEquals(
            listOf("b", "a", "c"),
            sortedItems(id).map { item -> item.trackId },
        )
    }

    @Test
    fun movingToTheSameIndexDoesNotTouchThePlaylist() = runBlocking {
        val id = repository.create("Mix", "")
        repository.addTracks(id, listOf("a", "b"))
        now = 9_000L

        repository.reorderToIndex(id, fromIndex = 1, toIndex = 1)

        assertEquals(1_000L, playlistDao.playlists.getValue(id).updatedAt)
    }

    @Test
    fun missingPlaylistAddsNothing() = runBlocking {
        val result = repository.addTracks("missing", listOf("a"))

        assertEquals(AddResult(added = 0, duplicates = emptyList()), result)
        assertTrue(playlistDao.items.isEmpty())
    }

    private fun sortedItems(playlistId: String): List<PlaylistItemEntity> =
        playlistDao.items[playlistId].orEmpty().sortedBy { item -> item.position }

    private fun item(playlistId: String, trackId: String, position: Double) =
        PlaylistItemEntity(
            id = "item-$trackId",
            playlistId = playlistId,
            trackId = trackId,
            position = position,
            addedAt = 1_000L,
        )
}
