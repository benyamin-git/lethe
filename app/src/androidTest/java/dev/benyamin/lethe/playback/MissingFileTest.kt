package dev.benyamin.lethe.playback

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.media3.session.SessionToken
import androidx.room3.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.HiltTestActivity
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.AndroidLibraryStorage
import dev.benyamin.lethe.ui.LetheRoot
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
class MissingFileTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    private lateinit var database: LetheDatabase
    private lateinit var trackDao: TrackDao
    private lateinit var queueRepository: QueueRepository
    private lateinit var storage: AndroidLibraryStorage
    private lateinit var controller: PlaybackController
    private lateinit var trackIds: List<String>
    private lateinit var files: List<File>

    @Before
    fun setUp() = runBlocking {
        hiltRule.inject()
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        trackDao = database.trackDao()
        storage = AndroidLibraryStorage(context)

        val source = File(context.cacheDir, "missing-file-source.wav")
        instrumentation.context.assets.open("audio/playback.wav").use { input ->
            source.outputStream().use { output -> input.copyTo(output) }
        }
        trackIds = listOf("missing-a", "missing-b", "missing-c")
        files = trackIds.map { id ->
            File(context.cacheDir, "$id.wav").apply {
                source.copyTo(this, overwrite = true)
            }
        }
        trackDao.upsertAll(
            trackIds.mapIndexed { index, id ->
                val file = files[index]
                TrackEntity(
                    id = id,
                    title = "Track $index",
                    artist = "Aria Dial",
                    album = "Glass Harbor",
                    albumArtist = "Aria Dial",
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
                    relativePath = "Missing/$id.wav",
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
            },
        )

        val clock = Clock { System.currentTimeMillis() }
        queueRepository = QueueRepository(database.queueDao(), trackDao, clock)
        controller = PlaybackController(
            context = context,
            trackDao = trackDao,
            queueRepository = queueRepository,
            playerStateRepository = PlayerStateRepository(database.queueDao(), clock),
            errorHandler = PlaybackErrorHandler(trackDao, clock),
            storage = storage,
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
        // The controller may still be finishing a player-state write when the
        // test ends; keep the in-memory database open so it cannot race a close.
    }

    @Test
    fun deletedQueueFileIsSkippedAndOfferedForRecovery() {
        // ExoPlayer may keep an open descriptor for a file it already started
        // preparing, so deleting it mid-play is not reliable. Removing the file
        // before the queue is prepared represents a track that vanished after
        // it was imported, which is exactly what the scan and sync paths see.
        assertTrue(files[1].delete())

        controller.playTracks(trackIds, startIndex = 0)
        awaitState { state -> state.currentTrackId == trackIds[0] && state.isPlaying }

        controller.next()

        val skipped = awaitState { state ->
            state.currentTrackId == trackIds[2] && state.isPlaying
        }
        assertEquals(trackIds[2], skipped.currentTrackId)
        val unavailable = awaitUnavailable { track -> track?.trackId == trackIds[1] }
        assertEquals("Track 1", unavailable.title)
        awaitMissingRow { entity -> entity?.filePath == "" }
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

    private fun awaitUnavailable(
        timeoutMs: Long = 15_000,
        predicate: (UnavailableTrack?) -> Boolean,
    ): UnavailableTrack {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            val track = controller.unavailable.value
            if (track != null && predicate(track)) {
                return track
            }
            Thread.sleep(50)
        }
        fail("Timed out waiting for the unavailable event. Last: ${controller.unavailable.value}")
        error("unreachable")
    }

    private fun awaitMissingRow(
        timeoutMs: Long = 15_000,
        predicate: (TrackEntity?) -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var last: TrackEntity? = null
        while (SystemClock.uptimeMillis() < deadline) {
            last = runBlocking { trackDao.getById(trackIds[1]) }
            if (predicate(last)) {
                assertTrue(last?.dirty == true)
                return
            }
            Thread.sleep(50)
        }
        fail("Timed out waiting for the track to be marked unavailable. Last: $last")
    }
}

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class UnavailableSheetTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun withoutAServerTheSheetOffersRemoval() {
        var removed = 0
        var dismissed = 0
        compose.setContent {
            LetheRoot(
                unavailableTrack = UnavailableTrack(
                    trackId = "missing-1",
                    title = "Low Tide",
                    artist = "Aria Dial",
                ),
                onRemoveUnavailable = { removed++ },
                onDismissUnavailable = { dismissed++ },
            )
        }

        compose.onNodeWithTag("unavailable-sheet").assertExists()
        compose.onNodeWithTag("unavailable-remove").performClick()

        assertEquals(1, removed)
        assertEquals(0, dismissed)
    }

    @Test
    fun withAServerTheSheetOffersADownload() {
        var downloads = 0
        compose.setContent {
            LetheRoot(
                unavailableTrack = UnavailableTrack(
                    trackId = "missing-1",
                    title = "Low Tide",
                    artist = "Aria Dial",
                ),
                canDownloadUnavailable = true,
                onDownloadUnavailable = { downloads++ },
            )
        }

        compose.onNodeWithTag("unavailable-sheet").assertExists()
        compose.onNodeWithTag("unavailable-download").performClick()

        assertEquals(1, downloads)
    }
}
