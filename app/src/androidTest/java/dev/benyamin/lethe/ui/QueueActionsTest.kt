package dev.benyamin.lethe.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.data.playlist.PlaylistRepository
import dev.benyamin.lethe.playback.PlaybackController
import dev.benyamin.lethe.playback.QueueRepository
import dev.benyamin.lethe.ui.queue.QueueActions
import dev.benyamin.lethe.ui.queue.QueueItemUi
import dev.benyamin.lethe.ui.queue.QueueScreen
import dev.benyamin.lethe.ui.queue.QueueUiState
import dev.benyamin.lethe.ui.queue.QueueViewModel
import dev.benyamin.lethe.ui.theme.LetheTheme
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QueueActionsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun draggingAQueueRowReportsTheNewIndex() {
        val moves = mutableListOf<Pair<Int, Int>>()
        setQueue(
            moves = moves,
        )

        val density = InstrumentationRegistry.getInstrumentation()
            .targetContext.resources.displayMetrics.density
        compose.onNodeWithTag("queue-drag-q2", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(0f, 80f * density))
            up()
        }
        compose.waitForIdle()

        assertEquals(listOf(1 to 2), moves)
    }

    @Test
    fun removeButtonDetachesOnlyThatQueueEntry() {
        val removed = mutableListOf<String>()
        setQueue(removed = removed)

        compose.onNodeWithTag("queue-remove-q2", useUnmergedTree = true).performClick()

        assertEquals(listOf("q2"), removed)
    }

    @Test
    fun clearAsksForConfirmationBeforeEmptyingTheQueue() {
        var cleared = 0
        setQueue(cleared = { cleared++ })

        compose.onNodeWithTag("queue-clear").performScrollTo().performClick()
        compose.onNodeWithTag("queue-clear-dialog").assertExists()
        assertEquals(0, cleared)

        compose.onNodeWithTag("queue-clear-confirm").performClick()

        assertEquals(1, cleared)
    }

    @Test
    fun cancellingClearKeepsTheQueue() {
        var cleared = 0
        setQueue(cleared = { cleared++ })

        compose.onNodeWithTag("queue-clear").performScrollTo().performClick()
        compose.onNodeWithTag("queue-clear-cancel").performClick()

        assertEquals(0, cleared)
    }

    @Test
    fun savingTheQueuePassesTheNameAndDescription() {
        var savedName: String? = null
        var savedDescription: String? = null
        setQueue(
            saved = { name, description ->
                savedName = name
                savedDescription = description
            },
        )

        compose.onNodeWithTag("queue-save").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-name").performTextInput("Road Mix")
        compose.onNodeWithTag("playlist-description").performTextInput("From the queue")
        compose.onNodeWithTag("playlist-save").performClick()

        assertEquals("Road Mix", savedName)
        assertEquals("From the queue", savedDescription)
    }

    private fun setQueue(
        moves: MutableList<Pair<Int, Int>> = mutableListOf(),
        removed: MutableList<String> = mutableListOf(),
        cleared: () -> Unit = {},
        saved: (String, String) -> Unit = { _, _ -> },
    ) {
        compose.setContent {
            LetheTheme {
                QueueScreen(
                    state = QueueUiState(
                        items = listOf(
                            item("q1", "song-a", "Nightfall"),
                            item("q2", "song-b", "Glass Harbor"),
                            item("q3", "song-c", "Low Tide"),
                        ),
                        currentIndex = 0,
                        isPlaying = true,
                    ),
                    actions = QueueActions(
                        select = {},
                        close = {},
                        remove = { id -> removed += id },
                        move = { from, to -> moves += from to to },
                        clear = cleared,
                        saveAsPlaylist = saved,
                    ),
                )
            }
        }
    }

    private fun item(itemId: String, trackId: String, title: String) = QueueItemUi(
        itemId = itemId,
        track = track(trackId, title),
        isCurrent = itemId == "q1",
    )

    private fun track(id: String, title: String) = Track(
        id = id,
        title = title,
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = AudioFormat.Flac,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/$id.flac",
        filePath = "/music/$id.flac",
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        addedAt = 1_000L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )
}

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class QueuePersistenceTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var queueRepository: QueueRepository

    @Inject
    lateinit var playlistRepository: PlaylistRepository

    @Inject
    lateinit var playbackController: PlaybackController

    private lateinit var viewModel: QueueViewModel

    @Before
    fun setUp() {
        hiltRule.inject()
        viewModel = QueueViewModel(
            playbackController = playbackController,
            queueRepository = queueRepository,
            playlistRepository = playlistRepository,
        )
    }

    @After
    fun tearDown() = runBlocking {
        queueRepository.clear()
        database.trackDao().deleteTracks(SEEDED_IDS)
    }

    @Test
    fun movingAnEntryRewritesThePlayOrder() = runBlocking {
        seedQueue()

        viewModel.move(fromIndex = 2, toIndex = 0)

        val entries = awaitQueue { entries ->
            entries.firstOrNull()?.track?.id == "queue-c"
        }
        assertEquals(
            listOf("queue-c", "queue-a", "queue-b"),
            entries.map { entry -> entry.track.id },
        )
    }

    @Test
    fun removingAnEntryClosesTheGap() = runBlocking {
        seedQueue()
        val middle = queueRepository.entries().first { entry ->
            entry.track.id == "queue-b"
        }

        viewModel.remove(middle.item.id)

        val entries = awaitQueue { entries ->
            entries.none { entry -> entry.track.id == "queue-b" }
        }
        assertEquals(
            listOf("queue-a", "queue-c"),
            entries.map { entry -> entry.track.id },
        )
    }

    @Test
    fun clearingEmptiesTheQueueAndClearsPlayback() = runBlocking {
        seedQueue()

        viewModel.clear()

        awaitQueue { entries -> entries.isEmpty() }
        withTimeout(5_000) {
            playbackController.state().first { state -> state.currentTrackId == null }
        }
        Unit
    }

    @Test
    fun savingKeepsQueueOrderAndRepeats() = runBlocking {
        database.trackDao().upsertAll(
            listOf(
                trackEntity("queue-a"),
                trackEntity("queue-b"),
            ),
        )
        queueRepository.replace(listOf("queue-b", "queue-a", "queue-b"))

        val name = "Queue copy ${System.nanoTime()}"
        val playlistId = viewModel.saveAsPlaylist(name, "Saved from the queue")

        val detail = playlistRepository.observe(playlistId).first()
        assertEquals(
            listOf("queue-b", "queue-a", "queue-b"),
            detail?.items?.map { item -> item.track.id },
        )
        assertEquals(name, detail?.summary?.name)
        playlistRepository.delete(playlistId)
    }

    private suspend fun seedQueue() {
        database.trackDao().upsertAll(
            listOf(
                trackEntity("queue-a"),
                trackEntity("queue-b"),
                trackEntity("queue-c"),
            ),
        )
        queueRepository.replace(listOf("queue-a", "queue-b", "queue-c"))
    }

    private suspend fun awaitQueue(
        predicate: (List<dev.benyamin.lethe.playback.QueueEntry>) -> Boolean,
    ) = withTimeout(5_000) {
        queueRepository.observeEntries().first(predicate)
    }

    private fun trackEntity(id: String) = TrackEntity(
        id = id,
        title = id,
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Queue/$id.flac",
        filePath = "/music/$id.flac",
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        importedAt = 1_000L,
        addedAt = 1_000L,
        updatedAt = 1_000L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )

    private companion object {
        val SEEDED_IDS = listOf("queue-a", "queue-b", "queue-c")
    }
}
