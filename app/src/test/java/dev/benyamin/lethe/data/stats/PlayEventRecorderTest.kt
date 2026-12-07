package dev.benyamin.lethe.data.stats

import dev.benyamin.lethe.data.FakePlayEventDao
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.util.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlayEventRecorderTest {

    private lateinit var dao: FakePlayEventDao
    private lateinit var recorder: PlayEventRecorder

    private var now = 1_700_000_000_000L

    private val clock = Clock { now }

    @Before
    fun setUp() {
        dao = FakePlayEventDao()
        recorder = PlayEventRecorder(
            clock = clock,
            repository = PlayEventRepository(dao),
            deviceId = "device-1",
        )
    }

    @Test
    fun exactlyHalfOfAShortTrackQualifiesAndOneMillisecondLessSkips() = runBlocking {
        val track = track(durationMs = 3_000L)

        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onProgress(1_499L)
        recorder.onTrackStopped()
        recorder.awaitPendingWrites()

        val short = dao.events.single { event -> event.listenedMs == 1_499L }
        assertTrue(short.skipped)
        assertFalse(short.completed)

        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onProgress(1_500L)
        recorder.onTrackStopped()
        recorder.awaitPendingWrites()

        val qualifying = dao.events.single { event -> event.listenedMs == 1_500L }
        assertFalse(qualifying.skipped)
        assertFalse(qualifying.completed)
    }

    @Test
    fun longTracksUseTheFourMinuteCap() = runBlocking {
        val track = track(durationMs = 60L * 60L * 1_000L)

        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onProgress(239_999L)
        recorder.onTrackStopped()
        recorder.awaitPendingWrites()
        assertTrue(dao.events.single { event -> event.listenedMs == 239_999L }.skipped)

        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onProgress(240_000L)
        recorder.onTrackStopped()
        recorder.awaitPendingWrites()
        assertFalse(dao.events.single { event -> event.listenedMs == 240_000L }.skipped)
    }

    @Test
    fun completionRecordsTheFullDuration() = runBlocking {
        val track = track(durationMs = 180_000L)

        recorder.onTrackStarted(track, positionMs = 30_000L)
        recorder.onProgress(5_000L)
        recorder.onTrackCompleted()
        recorder.awaitPendingWrites()

        val event = dao.events.single()
        assertEquals(180_000L, event.durationMs)
        assertEquals(180_000L, event.listenedMs)
        assertTrue(event.completed)
        assertFalse(event.skipped)
    }

    @Test
    fun seekingDoesNotAddListeningTime() = runBlocking {
        val track = track(durationMs = 180_000L)

        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onProgress(400L)
        // A seek reports no elapsed playback time; only real playing counts.
        recorder.onProgress(0L)
        recorder.onProgress(300L)
        recorder.onTrackStopped()
        recorder.awaitPendingWrites()

        assertEquals(700L, dao.events.single().listenedMs)
    }

    @Test
    fun theEventStoresSnapshotsTheDeviceAndTheLocalOffset() = runBlocking {
        val track = track(
            durationMs = 200_000L,
            title = "Low Tide",
            artist = "Aria Dial",
            album = "Glass Harbor",
            genre = "Shoegaze",
            artworkHash = "artwork-hash",
        )

        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onTrackCompleted()
        recorder.awaitPendingWrites()

        val event = dao.events.single()
        assertEquals("track-1", event.trackId)
        assertEquals("device-1", event.deviceId)
        assertEquals("Low Tide", event.titleSnapshot)
        assertEquals("Aria Dial", event.artistSnapshot)
        assertEquals("Glass Harbor", event.albumSnapshot)
        assertEquals("Shoegaze", event.genreSnapshot)
        assertEquals("artwork-hash", event.artworkHashSnapshot)
        assertEquals(200_000L, event.durationMs)
        assertEquals(now, event.playedAtUtc)
        assertEquals(now, event.createdAt)
        assertEquals(expectedOffsetMinutes(now), event.offsetMinutes)
        assertFalse(event.synced)
        assertTrue(event.id.isNotBlank())
    }

    @Test
    fun everyAttemptGetsANewIdAndKeepsTheEarlierEvent() = runBlocking {
        val track = track(durationMs = 3_000L)

        now = 1_000L
        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onProgress(2_000L)
        recorder.onTrackStopped()
        recorder.awaitPendingWrites()

        now = 2_000L
        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onProgress(100L)
        recorder.onTrackStopped()
        recorder.awaitPendingWrites()

        val events = dao.events.sortedBy { event -> event.playedAtUtc }
        assertEquals(2, events.size)
        assertNotEquals(events[0].id, events[1].id)
        assertFalse(events[0].skipped)
        assertTrue(events[1].skipped)
        assertEquals(100L, events[1].listenedMs)
    }

    @Test
    fun progressAfterAnAttemptEndsIsIgnored() = runBlocking {
        val track = track(durationMs = 10_000L)

        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onTrackStopped()
        recorder.onProgress(9_000L)
        recorder.onTrackCompleted()
        recorder.awaitPendingWrites()

        assertEquals(1, dao.events.size)
        assertTrue(dao.events.single().skipped)
        assertEquals(0L, dao.events.single().listenedMs)
    }

    @Test
    fun stoppingWithoutAnAttemptWritesNothing() = runBlocking {
        recorder.onTrackStopped()
        recorder.onTrackCompleted()
        recorder.awaitPendingWrites()

        assertTrue(dao.events.isEmpty())
    }

    @Test
    fun aNewStartClosesThePreviousAttemptAsASkip() = runBlocking {
        val track = track(durationMs = 10_000L)

        recorder.onTrackStarted(track, positionMs = 0L)
        recorder.onProgress(200L)
        recorder.onTrackStarted(track.copy(id = "track-2"), positionMs = 0L)
        recorder.onTrackStopped()
        recorder.awaitPendingWrites()

        assertEquals(2, dao.events.size)
        val first = dao.events.single { event -> event.trackId == "track-1" }
        assertTrue(first.skipped)
        assertEquals(200L, first.listenedMs)
        assertEquals("track-2", dao.events.single { event -> event.trackId == "track-2" }.trackId)
    }

    private fun track(
        durationMs: Long,
        title: String = "Song",
        artist: String = "Artist",
        album: String = "Album",
        genre: String? = "Rock",
        artworkHash: String? = null,
    ) = trackEntity(
        durationMs = durationMs,
        title = title,
        artist = artist,
        album = album,
        genre = genre,
        artworkHash = artworkHash,
    ).toTrack()

    private fun expectedOffsetMinutes(epochMillis: Long): Int =
        ZoneId.systemDefault()
            .rules
            .getOffset(Instant.ofEpochMilli(epochMillis))
            .totalSeconds / 60
}
