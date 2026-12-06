package dev.benyamin.lethe.data.playlist

import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlaylistRepositoryTest {

    private lateinit var playlistDao: FakePlaylistDao
    private lateinit var trackDao: FakeTrackDao
    private lateinit var repository: PlaylistRepository
    private var now = 1_000L

    @Before
    fun setUp() {
        playlistDao = FakePlaylistDao()
        trackDao = FakeTrackDao()
        repository = PlaylistRepository(
            playlistDao = playlistDao,
            trackDao = trackDao,
            clock = Clock { now },
        )
    }

    @Test
    fun createStoresTrimmedNamesAndAnUnsyncedRevision() = runBlocking {
        val id = repository.create("  Late Night Drive ", "  Slow synths  ")

        val stored = playlistDao.playlists.getValue(id)
        assertEquals("Late Night Drive", stored.name)
        assertEquals("Slow synths", stored.description)
        assertEquals(1_000L, stored.createdAt)
        assertEquals(1_000L, stored.updatedAt)
        assertEquals(0L, stored.baseRevision)
        assertTrue(stored.dirty)
        assertNull(stored.deletedAt)
    }

    @Test
    fun blankDescriptionIsStoredAsNull() = runBlocking {
        val id = repository.create("Mix", "   ")

        assertNull(playlistDao.playlists.getValue(id).description)
    }

    @Test
    fun updateKeepsIdentityAndRevisionAndMarksDirty() = runBlocking {
        val id = repository.create("Old", "Old description")
        now = 5_000L

        repository.update(id, "  New  ", "  New description ")

        val stored = playlistDao.playlists.getValue(id)
        assertEquals("New", stored.name)
        assertEquals("New description", stored.description)
        assertEquals(1_000L, stored.createdAt)
        assertEquals(5_000L, stored.updatedAt)
        assertEquals(0L, stored.baseRevision)
        assertTrue(stored.dirty)
    }

    @Test
    fun updateWithBlankNameDoesNotTouchThePlaylist() = runBlocking {
        val id = repository.create("Keep", "")

        val result = runCatching { repository.update(id, "   ", "") }

        assertTrue(result.isFailure)
        assertEquals("Keep", playlistDao.playlists.getValue(id).name)
    }

    @Test
    fun deleteWritesATombstoneAndLeavesItemsAlone() = runBlocking {
        val id = repository.create("Mix", "")
        playlistDao.items[id] = mutableListOf(item(id, "track-1", 0.0))
        now = 9_000L

        repository.delete(id)

        val stored = playlistDao.playlists.getValue(id)
        assertEquals(9_000L, stored.deletedAt)
        assertEquals(9_000L, stored.updatedAt)
        assertTrue(stored.dirty)
        assertEquals(1, playlistDao.items.getValue(id).size)
        assertNull(repository.observe(id).first())
    }

    @Test
    fun observeMapsItemsInPositionOrderAndSkipsDeletedTracks() = runBlocking {
        val id = repository.create("Mix", "")
        trackDao.storedById["a"] = trackEntity(id = "a", artworkHash = "art-a")
        trackDao.storedById["b"] = trackEntity(id = "b", artworkHash = "art-a")
        trackDao.storedById["c"] = trackEntity(id = "c")
        trackDao.storedById["d"] = trackEntity(id = "d", artworkHash = "art-c")
        trackDao.storedById["e"] = trackEntity(id = "e", artworkHash = "art-d")
        trackDao.storedById["f"] = trackEntity(id = "f", artworkHash = "art-e")
        playlistDao.items[id] = mutableListOf(
            item(id, "f", 60.0),
            item(id, "a", 10.0),
            item(id, "gone", 20.0),
            item(id, "b", 30.0),
            item(id, "c", 40.0),
        )

        val detail = checkNotNull(repository.observe(id).first())

        assertEquals(listOf("a", "b", "c", "f"), detail.items.map { item -> item.track.id })
        assertEquals(listOf(10.0, 30.0, 40.0, 60.0), detail.items.map { item -> item.position })
        assertEquals(4, detail.summary.trackCount)
        assertEquals(4 * 180_000L, detail.summary.totalDurationMs)
        assertEquals(listOf("art-a", "art-e"), detail.summary.coverHashes)
        assertFalse(detail.summary.coverHashes.size > 4)
    }

    @Test
    fun coverSelectionKeepsTheFirstFourDistinctArtworkHashes() {
        val tracks = listOf(
            trackEntity(id = "a", artworkHash = "one"),
            trackEntity(id = "b", artworkHash = "one"),
            trackEntity(id = "c", artworkHash = null),
            trackEntity(id = "d", artworkHash = "two"),
            trackEntity(id = "e", artworkHash = "three"),
            trackEntity(id = "f", artworkHash = "four"),
            trackEntity(id = "g", artworkHash = "five"),
        ).map { entity -> entity.toTrack() }

        assertEquals(listOf("one", "two", "three", "four"), coverHashes(tracks))
    }

    private fun item(playlistId: String, trackId: String, position: Double) =
        PlaylistItemEntity(
            id = "item-$trackId",
            playlistId = playlistId,
            trackId = trackId,
            position = position,
            addedAt = 1_000L,
        )
}
