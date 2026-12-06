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
    private lateinit var trackId: String

    @Before
    fun setUp() = runBlocking {
        hiltRule.inject()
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
        controller = PlaybackController(
            context = context,
            trackDao = database.trackDao(),
            queueRepository = QueueRepository(
                queueDao = database.queueDao(),
                trackDao = database.trackDao(),
                clock = clock,
            ),
            playerStateRepository = PlayerStateRepository(
                queueDao = database.queueDao(),
                clock = clock,
            ),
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
        controller.release()
        database.close()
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
