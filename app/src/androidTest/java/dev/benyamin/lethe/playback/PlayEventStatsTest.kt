package dev.benyamin.lethe.playback

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.media3.session.SessionToken
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.AndroidLibraryStorage
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlayEventStatsTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var database: LetheDatabase

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    private lateinit var controller: PlaybackController
    private lateinit var files: List<File>

    private val firstId = "stats-playback-first"
    private val secondId = "stats-playback-second"
    private val ids = listOf(firstId, secondId)

    @Before
    fun setUp() = runBlocking {
        hiltRule.inject()
        deleteTestData()

        val source = File(context.cacheDir, "stats-source.wav")
        instrumentation.context.assets.open("audio/playback.wav").use { input ->
            source.outputStream().use { output -> input.copyTo(output) }
        }
        files = ids.mapIndexed { index, id ->
            File(context.cacheDir, "$id.wav").apply {
                source.copyTo(this, overwrite = true)
            }.also { file ->
                database.trackDao().upsert(
                    track(
                        id = id,
                        title = if (index == 0) "Stats One" else "Stats Two",
                        file = file,
                    ),
                )
            }
        }

        val clock = Clock { System.currentTimeMillis() }
        controller = PlaybackController(
            context = context,
            trackDao = database.trackDao(),
            queueRepository = QueueRepository(
                queueDao = database.queueDao(),
                trackDao = database.trackDao(),
                clock = clock,
            ),
            playerStateRepository = PlayerStateRepository(database.queueDao(), clock),
            errorHandler = PlaybackErrorHandler(database.trackDao(), clock),
            storage = AndroidLibraryStorage(context),
            clock = clock,
            sessionToken = SessionToken(
                context,
                ComponentName(context, PlaybackService::class.java),
            ),
        )
    }

    @After
    fun tearDown() = runBlocking {
        controller.clearQueue()
        awaitState { state -> state.currentTrackId == null }
        // Let the service observer finish its final write before the rows are
        // removed; the next test starts from a clean history.
        Thread.sleep(700)
        controller.release()
        deleteTestData()
        files.forEach { file -> file.delete() }
    }

    @Test
    fun listeningPastHalfRecordsAQualifyingPlayAndItsSnapshot() {
        controller.playTracks(ids, startIndex = 0)
        awaitState { state -> state.currentTrackId == firstId && state.isPlaying }

        Thread.sleep(2_300)
        controller.next()
        awaitState { state -> state.currentTrackId == secondId && state.isPlaying }

        val event = awaitEvent(firstId) { candidate -> !candidate.skipped }
        assertTrue(event.listenedMs >= 1_500L)
        assertFalse(event.completed)
        assertEquals("Stats One", event.titleSnapshot)
        assertEquals("Aria Dial", event.artistSnapshot)
        assertEquals("Glass Harbor", event.albumSnapshot)
        assertEquals("Rock", event.genreSnapshot)
        assertEquals(3_000L, event.durationMs)
        assertFalse(event.synced)
    }

    @Test
    fun stoppingBeforeHalfRecordsASkip() {
        controller.playTracks(ids, startIndex = 0)
        awaitState { state -> state.currentTrackId == firstId && state.isPlaying }

        Thread.sleep(700)
        controller.next()
        awaitState { state -> state.currentTrackId == secondId && state.isPlaying }

        val event = awaitEvent(firstId) { candidate -> candidate.skipped }
        assertTrue(event.listenedMs < 1_500L)
        assertFalse(event.completed)
    }

    private fun track(id: String, title: String, file: File): TrackEntity = TrackEntity(
        id = id,
        title = title,
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = if (id == firstId) 1 else 2,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 3_000L,
        format = "wav",
        sampleRate = 44_100,
        channels = 1,
        bitRate = 705_600,
        relativePath = "Stats/$id.wav",
        filePath = file.absolutePath,
        fileSize = file.length(),
        blobHash = sha256(file),
        artworkHash = null,
        importedAt = 1L,
        addedAt = 1L,
        updatedAt = 1L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )

    private fun awaitEvent(
        trackId: String,
        timeoutMs: Long = 15_000,
        predicate: (PlayEventEntity) -> Boolean,
    ): PlayEventEntity {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var last: List<PlayEventEntity> = emptyList()
        while (SystemClock.uptimeMillis() < deadline) {
            last = runBlocking {
                database.playEventDao().observeForTrack(trackId).first()
            }
            last.firstOrNull(predicate)?.let { event -> return event }
            Thread.sleep(50)
        }
        fail("Timed out waiting for a play event for $trackId. Last: $last")
        error("unreachable")
    }

    private fun awaitState(
        timeoutMs: Long = 15_000,
        predicate: (PlayerUiState) -> Boolean,
    ): PlayerUiState {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            val state = controller.state().value
            if (predicate(state)) {
                return state
            }
            Thread.sleep(50)
        }
        fail("Timed out waiting for playback state. Last: ${controller.state().value}")
        error("unreachable")
    }

    private suspend fun deleteTestData() {
        database.trackDao().deleteTracks(ids)
        database.useWriterConnection { connection ->
            connection.usePrepared(
                "DELETE FROM play_events WHERE trackId IN ('$firstId', '$secondId')",
            ) { statement ->
                statement.step()
            }
        }
    }
}
