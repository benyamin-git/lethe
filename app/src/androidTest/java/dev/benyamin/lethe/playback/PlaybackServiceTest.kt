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
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.AndroidLibraryStorage
import dev.benyamin.lethe.data.settings.SettingsRepository
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import dev.benyamin.lethe.util.trackIdForSha256
import java.io.File
import javax.inject.Inject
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
class PlaybackServiceTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    private lateinit var database: LetheDatabase
    private lateinit var controller: PlaybackController
    private lateinit var queueRepository: QueueRepository
    private lateinit var trackId: String

    @Before
    fun setUp() = runBlocking {
        hiltRule.inject()
        // Other playback tests share this process; start from a stopped service
        // so no stale queue or player state can satisfy an await.
        context.stopService(Intent(context, PlaybackService::class.java))
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()

        val audioFile = File(context.cacheDir, "playback-test.wav")
        instrumentation.context.assets.open("audio/playback.wav").use { input ->
            audioFile.outputStream().use { output -> input.copyTo(output) }
        }

        val hash = sha256(audioFile)
        trackId = trackIdForSha256(hash)
        database.trackDao().upsert(
            TrackEntity(
                id = trackId,
                title = "Playback Test",
                artist = "Lethe",
                album = "Tests",
                albumArtist = "Lethe",
                year = 2026,
                trackNo = 1,
                discNo = 1,
                genre = null,
                composer = null,
                comment = null,
                durationMs = 3_000L,
                format = "wav",
                sampleRate = 44_100,
                channels = 1,
                bitRate = 705_600,
                relativePath = "Playback/playback-test.wav",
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
            ),
        )

        val clock = Clock { System.currentTimeMillis() }
        queueRepository = QueueRepository(
            queueDao = database.queueDao(),
            trackDao = database.trackDao(),
            clock = clock,
        )
        controller = PlaybackController(
            context = context,
            trackDao = database.trackDao(),
            queueRepository = queueRepository,
            playerStateRepository = PlayerStateRepository(
                queueDao = database.queueDao(),
                clock = clock,
            ),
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
    fun tearDown() {
        // The controller may still be finishing a player-state write when the
        // test ends. Keep the in-memory database open so that write cannot race
        // with a close; each test builds its own instance.
        controller.release()
        context.stopService(Intent(context, PlaybackService::class.java))
    }

    @Test
    fun playsPausesSeeksAndReportsPosition() {
        controller.playTracks(listOf(trackId), startIndex = 0)

        awaitState { state ->
            state.currentTrackId == trackId && state.isPlaying && state.durationMs >= 2_900
        }
        awaitState { state -> state.positionMs > 100 }

        controller.togglePlayPause()
        val paused = awaitState { state -> !state.isPlaying }
        assertTrue("position should advance before pausing", paused.positionMs > 0)

        controller.seekTo(1_500)
        awaitState { state -> state.positionMs in 1_400..1_700 }

        controller.togglePlayPause()
        awaitState { state -> state.isPlaying && state.positionMs >= 1_500 }
    }

    @Test
    fun queueEditsKeepThePlayerInSync() = runBlocking {
        val original = checkNotNull(database.trackDao().getById(trackId))
        val second = original.copy(
            id = "playback-queue-second",
            title = "Second",
            relativePath = "Playback/second.wav",
        )
        val third = original.copy(
            id = "playback-queue-third",
            title = "Third",
            relativePath = "Playback/third.wav",
        )
        database.trackDao().upsertAll(listOf(second, third))

        controller.playTracks(listOf(trackId, second.id, third.id), startIndex = 0)
        awaitState { state -> state.currentTrackId == trackId && state.isPlaying }

        val initial = queueRepository.entries()
        assertEquals(
            listOf(trackId, second.id, third.id),
            initial.map { entry -> entry.track.id },
        )

        controller.removeQueueItem(initial[0].item.id)
        awaitState { state -> state.currentTrackId == second.id && state.isPlaying }
        awaitEntries { entries ->
            entries.map { entry -> entry.track.id } == listOf(second.id, third.id)
        }

        controller.moveQueueItem(fromIndex = 0, toIndex = 1)
        awaitEntries { entries ->
            entries.map { entry -> entry.track.id } == listOf(third.id, second.id)
        }
        assertEquals(second.id, controller.state().value.currentTrackId)

        controller.clearQueue()
        awaitState { state -> state.currentTrackId == null && !state.isPlaying }
        assertTrue(queueRepository.entries().isEmpty())
    }

    @Test
    fun noisyAudioPausesOnlyWhenTheSettingIsEnabled() = runBlocking<Unit> {
        settingsRepository.setPauseOnHeadphoneDisconnect(false)

        controller.playTracks(listOf(trackId), startIndex = 0)
        awaitState { state -> state.currentTrackId == trackId && state.isPlaying }
        awaitNoisySetting(enabled = false)

        sendNoisyAudio()
        Thread.sleep(500)
        assertTrue(
            "playback should continue when pause on disconnect is off",
            controller.state().value.isPlaying,
        )

        settingsRepository.setPauseOnHeadphoneDisconnect(true)
        awaitNoisySetting(enabled = true)

        sendNoisyAudio()
        awaitState { state -> !state.isPlaying }
    }

    private fun awaitNoisySetting(enabled: Boolean, timeoutMs: Long = 10_000) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (NoisyAudioTestProbe.pauseEnabled == enabled) {
                return
            }
            Thread.sleep(50)
        }
        fail(
            "Timed out waiting for noisy audio setting $enabled. " +
                "Probe: ${NoisyAudioTestProbe.pauseEnabled}",
        )
    }

    private fun sendNoisyAudio() {
        context.sendBroadcast(
            Intent(NOISY_AUDIO_TEST_ACTION).setPackage(context.packageName),
        )
    }

    private fun awaitEntries(
        timeoutMs: Long = 15_000,
        predicate: (List<QueueEntry>) -> Boolean,
    ): List<QueueEntry> {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            val entries = runBlocking { queueRepository.entries() }
            if (predicate(entries)) {
                return entries
            }
            Thread.sleep(50)
        }
        fail(
            "Timed out waiting for queue state. Last: " +
                runBlocking { queueRepository.entries() }.map { entry -> entry.track.id },
        )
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
        fail("Timed out waiting for playback state. Last state: ${controller.state().value}")
        error("unreachable")
    }
}
