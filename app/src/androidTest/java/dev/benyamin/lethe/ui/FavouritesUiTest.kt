package dev.benyamin.lethe.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.HiltTestActivity
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.data.settings.SettingsRepository
import dev.benyamin.lethe.playback.PlaybackController
import dev.benyamin.lethe.playback.QueueRepository
import dev.benyamin.lethe.ui.nowplaying.NowPlayingActions
import dev.benyamin.lethe.ui.nowplaying.NowPlayingScreen
import dev.benyamin.lethe.ui.nowplaying.NowPlayingUiState
import dev.benyamin.lethe.ui.nowplaying.NowPlayingViewModel
import dev.benyamin.lethe.ui.queue.QueueActions
import dev.benyamin.lethe.ui.queue.QueueItemUi
import dev.benyamin.lethe.ui.queue.QueueScreen
import dev.benyamin.lethe.ui.queue.QueueUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class FavouritesUiTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var libraryRepository: LibraryRepository

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var queueRepository: QueueRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var exclusions: ExclusionRepository

    private lateinit var playbackViewModel: NowPlayingViewModel

    @Before
    fun setUp() {
        hiltRule.inject()
        playbackViewModel = NowPlayingViewModel(
            playbackController = playbackController,
            queueRepository = queueRepository,
            settingsRepository = settingsRepository,
            libraryRepository = libraryRepository,
            exclusions = exclusions,
        )
        runBlocking { database.trackDao().upsertAll(listOf(seedTrack())) }
    }

    @After
    fun tearDown() = runBlocking {
        queueRepository.clear()
        database.trackDao().deleteTracks(listOf(TRACK_ID))
    }

    @Test
    fun nowPlayingHeartFavouritesTheTrack() {
        val track = storedTrack()
        var state by mutableStateOf(
            NowPlayingUiState(track = track, durationMs = track.durationMs),
        )

        compose.setContent {
            LetheTheme {
                NowPlayingScreen(
                    state = state,
                    actions = NowPlayingActions(
                        playPause = {},
                        next = {},
                        previous = {},
                        seek = {},
                        toggleShuffle = {},
                        cycleRepeat = {},
                        openQueue = {},
                        openTags = {},
                        toggleFavourite = { favourite ->
                            playbackViewModel.setFavourite(TRACK_ID, favourite)
                            state = state.copy(
                                track = state.track?.copy(favourite = favourite),
                            )
                        },
                    ),
                    onClose = {},
                )
            }
        }

        compose.onNodeWithContentDescription("Add to favourites").assertExists()
        compose.onNodeWithTag("now-playing-favourite").performClick()

        compose.onNodeWithContentDescription("Remove from favourites").assertExists()
        val row = awaitFavourite()
        assertTrue(row.favourite)
        assertTrue(row.dirty)
    }

    @Test
    fun songsRowHeartFavouritesTheTrack() {
        compose.setContent {
            LetheRoot(onToggleFavourite = playbackViewModel::setFavourite)
        }

        openSongs()
        compose.onNodeWithTag("favourite-$TRACK_ID").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("Remove from favourites")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        val row = awaitFavourite()
        assertTrue(row.favourite)
        assertTrue(row.dirty)
    }

    @Test
    fun favouritesTabListsTheTrackAndRemovingTheHeartEmptiesIt() {
        runBlocking { libraryRepository.setFavourite(TRACK_ID, true) }
        compose.setContent {
            LetheRoot(onToggleFavourite = playbackViewModel::setFavourite)
        }

        compose.onNodeWithTag("library-tab-favourites")
            .performScrollTo()
            .performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-$TRACK_ID")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithTag("favourite-$TRACK_ID").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("No favourites yet")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertFalse(runBlocking { database.trackDao().getById(TRACK_ID)!!.favourite })
    }

    @Test
    fun homeFavouritesPanelAppearsAfterFavouriting() {
        compose.setContent {
            LetheRoot(onToggleFavourite = playbackViewModel::setFavourite)
        }

        compose.onNodeWithTag("home-favourites").assertDoesNotExist()

        openSongs()
        compose.onNodeWithTag("favourite-$TRACK_ID").performClick()
        awaitFavourite()

        compose.onNodeWithTag("library-tab-home")
            .performScrollTo()
            .performClick()
        compose.onNodeWithTag("library-home")
            .performScrollToNode(hasTestTag("home-favourites"))
        compose.onNodeWithTag("home-favourites").assertExists()
        compose.onNodeWithText("1 song").assertExists()

        compose.onNodeWithTag("home-favourites-see-all").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-$TRACK_ID")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun selectionModeHidesTheRowHeart() {
        compose.setContent {
            LetheRoot(onToggleFavourite = playbackViewModel::setFavourite)
        }

        openSongs()
        compose.onNodeWithTag("song-row-$TRACK_ID").performTouchInput { longClick() }

        compose.onNodeWithTag("selection-header").assertExists()
        compose.onNodeWithTag("favourite-$TRACK_ID").assertDoesNotExist()
        assertFalse(storedTrack().favourite)
    }

    @Test
    fun queueHeartFavouritesTheTrack() {
        val track = storedTrack()
        compose.setContent {
            LetheTheme {
                QueueScreen(
                    state = QueueUiState(
                        items = listOf(
                            QueueItemUi(
                                itemId = "q1",
                                track = track,
                                isCurrent = true,
                            ),
                        ),
                        currentIndex = 0,
                        isPlaying = true,
                    ),
                    actions = QueueActions(
                        select = {},
                        close = {},
                        toggleFavourite = playbackViewModel::setFavourite,
                    ),
                )
            }
        }

        compose.onNodeWithTag("favourite-$TRACK_ID").performClick()

        val row = awaitFavourite()
        assertTrue(row.favourite)
        assertTrue(row.dirty)
    }

    private fun openSongs() {
        compose.onNodeWithTag("library-tab-songs")
            .performScrollTo()
            .performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("favourite-$TRACK_ID")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    private fun storedTrack() = runBlocking {
        database.trackDao().getById(TRACK_ID)!!.toTrack()
    }

    private fun awaitFavourite(): TrackEntity = runBlocking {
        withTimeout(5_000) {
            database.trackDao().observeById(TRACK_ID)
                .first { row -> row?.favourite == true }
        }!!
    }

    private fun seedTrack() = TrackEntity(
        id = TRACK_ID,
        title = "First Light",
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
        bitRate = 320_000,
        relativePath = "Root/Sub/$TRACK_ID.flac",
        filePath = "/music/Root/Sub/$TRACK_ID.flac",
        fileSize = 1_000L,
        blobHash = "blob-$TRACK_ID",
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
        const val TRACK_ID = "favourite-track"
    }
}
