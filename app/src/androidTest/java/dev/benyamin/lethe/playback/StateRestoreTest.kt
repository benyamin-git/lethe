package dev.benyamin.lethe.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.media3.session.SessionToken
import androidx.room3.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.dao.QueueDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.AndroidLibraryStorage
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class StateRestoreTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    private lateinit var database: LetheDatabase
    private lateinit var queueRepository: QueueRepository
    private lateinit var queueDao: QueueDao
    private lateinit var trackDao: TrackDao
    private lateinit var storage: AndroidLibraryStorage
    private lateinit var trackIds: List<String>
    private val controllers = mutableListOf<PlaybackController>()

    @Before
    fun setUp() = runBlocking {
        hiltRule.inject()
        // Start from a stopped service so an earlier test's queue cannot be
        // mistaken for the restored state.
        context.stopService(Intent(context, PlaybackService::class.java))
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        queueDao = database.queueDao()
        trackDao = database.trackDao()
        storage = AndroidLibraryStorage(context)

        val audioFile = File(context.cacheDir, "state-restore-test.wav")
        instrumentation.context.assets.open("audio/playback.wav").use { input ->
            audioFile.outputStream().use { output -> input.copyTo(output) }
        }
        val hash = sha256(audioFile)

        trackIds = (1..3).map { index -> "state-restore-$index" }
        trackDao.upsertAll(
            trackIds.mapIndexed { index, id ->
                TrackEntity(
                    id = id,
                    title = "Restore ${index + 1}",
                    artist = "Lethe",
                    album = "Tests",
                    albumArtist = "Lethe",
                    year = 2026,
                    trackNo = index + 1,
                    discNo = 1,
                    genre = null,
                    composer = null,
                    comment = null,
                    durationMs = 3_000L,
                    format = "wav",
                    sampleRate = 44_100,
                    channels = 1,
                    bitRate = 705_600,
                    relativePath = "Restore/$id.wav",
                    filePath = audioFile.absolutePath,
                    fileSize = audioFile.length(),
                    blobHash = hash,
                    artworkHash = null,
                    importedAt = 1L,
                    addedAt = 1L,
                    updatedAt = 1L,
                    lastPlayedAt = null,
                    baseRevision = null,
                    dirty = true,
                    deletedAt = null,
                )
            },
        )

        val clock = Clock { System.currentTimeMillis() }
        queueRepository = QueueRepository(queueDao, trackDao, clock)
    }

    @After
    fun tearDown() {
        controllers.forEach { controller -> controller.release() }
        context.stopService(Intent(context, PlaybackService::class.java))
        // The controller can still be writing player state during teardown;
        // keep the in-memory database open so that write cannot race a close.
    }

    @Test
    fun restartRestoresPausedPositionShuffleAndRepeat() {
        val first = createController()
        first.playTracks(trackIds, startIndex = 0, shuffle = true)
        awaitState(first) { state ->
            state.currentTrackId == trackIds[0] && state.isPlaying && state.shuffle
        }
        first.seekTo(1_500L)
        awaitState(first) { state -> state.positionMs in 1_400L..1_800L }
        assertTrue(first.state().value.toString(), first.state().value.shuffle)

        first.cycleRepeat()
        first.cycleRepeat()
        awaitState(first) { state -> state.repeat == RepeatMode.One }
        assertTrue(first.state().value.toString(), first.state().value.shuffle)

        first.togglePlayPause()
        awaitState(first) { state ->
            !state.isPlaying && state.positionMs >= 1_200L
        }
        assertTrue(first.state().value.toString(), first.state().value.shuffle)
        awaitSavedState { saved ->
            saved != null &&
                saved.positionMs >= 1_200L &&
                saved.shuffle &&
                saved.repeat == RepeatMode.One
        }
        first.release()
        controllers.remove(first)

        val second = createController()
        controllers += second
        val restored = awaitState(second) { state ->
            state.currentTrackId == trackIds[0] &&
                !state.isPlaying &&
                state.shuffle &&
                state.repeat == RepeatMode.One &&
                state.positionMs in 1_200L..1_800L
        }

        assertEquals(trackIds[0], restored.currentTrackId)
        assertTrue(restored.positionMs >= 1_200L)
        assertTrue(restored.shuffle)
        assertEquals(RepeatMode.One, restored.repeat)
    }

    private fun createController(): PlaybackController {
        val clock = Clock { System.currentTimeMillis() }
        val controller = PlaybackController(
            context = context,
            trackDao = trackDao,
            queueRepository = queueRepository,
            playerStateRepository = PlayerStateRepository(queueDao, clock),
            errorHandler = PlaybackErrorHandler(trackDao, clock),
            storage = storage,
            clock = clock,
            sessionToken = SessionToken(
                context,
                ComponentName(context, PlaybackService::class.java),
            ),
        )
        controllers += controller
        return controller
    }

    private fun awaitSavedState(
        timeoutMs: Long = 15_000,
        predicate: (SavedPlayerState?) -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var last: SavedPlayerState? = null
        while (SystemClock.uptimeMillis() < deadline) {
            last = runBlocking { PlayerStateRepository(queueDao, Clock { System.currentTimeMillis() }).restore() }
            if (predicate(last)) {
                return
            }
            Thread.sleep(50)
        }
        fail("Timed out waiting for the player state to persist. Last: $last")
    }

    private fun awaitState(
        controller: PlaybackController,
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
        fail("Timed out waiting for restored playback state. Last: ${controller.state().value}")
        error("unreachable")
    }
}
