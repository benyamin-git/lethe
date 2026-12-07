package dev.benyamin.lethe.playback

import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlaybackErrorHandlerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var trackDao: FakeTrackDao
    private lateinit var handler: PlaybackErrorHandler

    private val clock = Clock { 4_242L }

    @Before
    fun setUp() {
        trackDao = FakeTrackDao()
        handler = PlaybackErrorHandler(trackDao, clock)
    }

    @Test
    fun deletedFileIsClassifiedAsMissing() = runBlocking {
        val file = temporaryFolder.newFile("missing.wav")
        val track = track(file)
        file.delete()

        assertEquals(PlaybackFailure.Missing(track.id), handler.classifyFailure(track))
    }

    @Test
    fun changedFileIsClassifiedAsHashMismatch() = runBlocking {
        val file = temporaryFolder.newFile("changed.wav").apply { writeBytes(byteArrayOf(1)) }
        val expected = sha256(file)
        val track = track(file, hash = expected)
        file.writeBytes(byteArrayOf(2))

        assertEquals(
            PlaybackFailure.HashMismatch(track.id),
            handler.classifyFailure(track),
        )
    }

    @Test
    fun intactFileIsClassifiedAsCorruptWhenThePlayerStillFails() = runBlocking {
        val file = temporaryFolder.newFile("corrupt.wav").apply { writeBytes(byteArrayOf(3)) }
        val track = track(file, hash = sha256(file))

        assertEquals(PlaybackFailure.Corrupt(track.id), handler.classifyFailure(track))
    }

    @Test
    fun handlingMarksTheTrackUnavailableAndRequestsTheNextItem() = runBlocking {
        val failures = listOf(
            PlaybackFailure.Missing("track-1"),
            PlaybackFailure.Corrupt("track-1"),
            PlaybackFailure.HashMismatch("track-1"),
        )

        failures.forEach { failure ->
            val entity = trackEntity(failure.trackId, filePath = "/music/track-1.wav")
            trackDao.upsert(entity)
            val event = async(start = CoroutineStart.UNDISPATCHED) {
                handler.events.first()
            }

            val recovery = handler.handle(failure, currentIndex = 0, itemCount = 3)

            assertEquals(PlaybackRecovery.SkipTo(1), recovery)
            assertEquals(
                PlaybackEvent.Unavailable(failure.trackId),
                event.await(),
            )
            val saved = checkNotNull(trackDao.getById(failure.trackId))
            assertEquals("", saved.filePath)
            assertTrue(saved.dirty)
            assertEquals(4_242L, saved.updatedAt)
        }
    }

    @Test
    fun handlingTheLastItemStopsInsteadOfWrapping() = runBlocking {
        trackDao.upsert(trackEntity("track-1", filePath = "/music/track-1.wav"))

        val recovery = handler.handle(
            PlaybackFailure.Missing("track-1"),
            currentIndex = 2,
            itemCount = 3,
        )

        assertEquals(PlaybackRecovery.Stop, recovery)
    }

    @Test
    fun handlingAnUnknownOrEmptyQueueStops() = runBlocking {
        val recovery = handler.handle(
            PlaybackFailure.Corrupt("not-in-library"),
            currentIndex = 0,
            itemCount = 0,
        )

        assertEquals(PlaybackRecovery.Stop, recovery)
        assertEquals(null, trackDao.getById("not-in-library"))
    }

    @Test
    fun anAlreadyMissingTrackIsNotRewritten() = runBlocking {
        trackDao.upsert(
            trackEntity("track-1", filePath = "").copy(dirty = false, updatedAt = 1L),
        )

        handler.handle(
            PlaybackFailure.Missing("track-1"),
            currentIndex = 0,
            itemCount = 2,
        )

        val saved = checkNotNull(trackDao.getById("track-1"))
        assertEquals("", saved.filePath)
        assertFalse(saved.dirty)
        assertEquals(1L, saved.updatedAt)
    }

    private fun track(file: File, hash: String = sha256(file)) =
        trackEntity("track-1", filePath = file.absolutePath, hash = hash).toTrack()

    private fun trackEntity(
        id: String,
        filePath: String,
        hash: String = "0".repeat(64),
    ) = TrackEntity(
        id = id,
        title = "Title $id",
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = null,
        composer = null,
        comment = null,
        durationMs = 3_000L,
        format = "wav",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 705_600,
        relativePath = "Music/$id.wav",
        filePath = filePath,
        fileSize = 1L,
        blobHash = hash,
        artworkHash = null,
        importedAt = 1L,
        addedAt = 1L,
        updatedAt = 1L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = false,
        deletedAt = null,
    )
}
