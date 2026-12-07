package dev.benyamin.lethe.playback

import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.util.Clock
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlayerStateTest {

    private lateinit var queueDao: FakeQueueDao
    private lateinit var queueRepository: QueueRepository
    private lateinit var playerStateRepository: PlayerStateRepository

    private val clock = Clock { 99L }

    @Before
    fun setUp() {
        runBlocking {
            queueDao = FakeQueueDao()
            val trackDao = FakeTrackDao()
            listOf("a", "b", "c", "d").forEach { id ->
                trackDao.tracks[id] = trackEntity(id)
            }
            queueRepository = QueueRepository(queueDao, trackDao, clock)
            playerStateRepository = PlayerStateRepository(queueDao, clock)
            queueRepository.replace(listOf("a", "b", "c", "d"))
        }
    }

    @Test
    fun shuffleChangesThePlayOrderAndKeepsTheOriginalOrder() = runBlocking {
        val original = queueRepository.entries().map { entry -> entry.track.id }

        val shuffled = queueRepository.shuffle(Random(7)).map { entry -> entry.track.id }

        assertEquals(original.toSet(), shuffled.toSet())
        assertNotEquals(original, shuffled)
        assertEquals(
            original,
            queueRepository.entries().map { entry -> entry.track.id },
        )
    }

    @Test
    fun shuffledOrderStaysStableUntilItChanges() = runBlocking {
        val shuffled = queueRepository.shuffle(Random(11)).map { entry -> entry.track.id }

        assertEquals(
            shuffled,
            queueRepository.playbackEntries().map { entry -> entry.track.id },
        )
        assertEquals(
            shuffled,
            queueRepository.playbackEntries().map { entry -> entry.track.id },
        )
    }

    @Test
    fun disablingShuffleRestoresTheExactOriginalOrder() = runBlocking {
        val original = queueRepository.entries().map { entry -> entry.track.id }
        queueRepository.shuffle(Random(3))

        val restored = queueRepository.restoreOriginalOrder()
            .map { entry -> entry.track.id }

        assertEquals(original, restored)
        assertEquals(
            original,
            queueRepository.playbackEntries().map { entry -> entry.track.id },
        )
        assertEquals(
            original,
            queueRepository.entries().map { entry -> entry.track.id },
        )
    }

    @Test
    fun shuffleLeavesASingleEntryAlone() = runBlocking {
        queueRepository.replace(listOf("a"))

        val shuffled = queueRepository.shuffle(Random(5)).map { entry -> entry.track.id }

        assertEquals(listOf("a"), shuffled)
    }

    @Test
    fun repeatModeCyclesOffAllOne() {
        assertEquals(RepeatMode.All, RepeatMode.Off.next())
        assertEquals(RepeatMode.One, RepeatMode.All.next())
        assertEquals(RepeatMode.Off, RepeatMode.One.next())
    }

    @Test
    fun playerStateRestoresQueueItemPositionAndModes() = runBlocking {
        val itemId = queueRepository.entries()[1].item.id

        playerStateRepository.save(
            currentItemId = itemId,
            positionMs = 4_321L,
            shuffle = true,
            repeat = RepeatMode.One,
        )

        val restored = playerStateRepository.restore()
        assertEquals(itemId, restored?.currentItemId)
        assertEquals(4_321L, restored?.positionMs)
        assertTrue(restored?.shuffle == true)
        assertEquals(RepeatMode.One, restored?.repeat)
        assertEquals(99L, queueDao.playerState?.updatedAt)
    }

    private fun trackEntity(id: String) = TrackEntity(
        id = id,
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
