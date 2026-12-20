package dev.benyamin.lethe

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.ui.LetheRoot
import dev.benyamin.lethe.ui.nowplaying.NowPlayingUiState
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class NavigationTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun bottomNavOpensEachTopLevelScreen() {
        compose.setContent { LetheRoot() }

        compose.onNodeWithTag("library-screen").assertExists()

        compose.onNodeWithTag("library-search").performClick()
        compose.onNodeWithTag("search-screen").assertExists()
        compose.onNodeWithTag("search-back").performClick()
        compose.onNodeWithTag("library-screen").assertExists()

        compose.onNodeWithTag("nav-queue").performClick()
        compose.onNodeWithTag("queue-screen").assertExists()
        assertTrue(
            compose.onAllNodesWithContentDescription("Back")
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        compose.onNodeWithTag("nav-now-playing").performClick()
        compose.onNodeWithTag("now-playing-screen").assertExists()
        assertTrue(
            compose.onAllNodesWithContentDescription("Back")
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        compose.onNodeWithTag("nav-stats").performClick()
        compose.onNodeWithTag("stats-screen").assertExists()

        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-screen").assertExists()

        compose.onNodeWithTag("nav-library").performClick()
        compose.onNodeWithTag("library-screen").assertExists()

        listOf(
            "nav-library",
            "nav-queue",
            "nav-now-playing",
            "nav-stats",
            "nav-settings",
        ).forEach { tag -> compose.onNodeWithTag(tag).assertExists() }
    }

    @Test
    fun downloadIconOpensPageWithBackAndKeepsFiveBottomDestinations() {
        compose.setContent { LetheRoot() }

        compose.onNodeWithTag("library-download").assertExists().performClick()
        compose.onNodeWithTag("download-screen").assertExists()
        compose.onNodeWithTag("download-back").assertExists()
        compose.onNodeWithText("Download").assertExists()
        listOf(
            "nav-library",
            "nav-queue",
            "nav-now-playing",
            "nav-stats",
            "nav-settings",
        ).forEach { tag -> compose.onNodeWithTag(tag).assertDoesNotExist() }

        compose.onNodeWithTag("download-back").performClick()
        compose.onNodeWithTag("library-screen").assertExists()
        listOf(
            "nav-library",
            "nav-queue",
            "nav-now-playing",
            "nav-stats",
            "nav-settings",
        ).forEach { tag -> compose.onNodeWithTag(tag).assertExists() }
    }

    @Test
    fun miniPlayerShowsOnDetailRoutesAndHidesOnNowPlaying() {
        compose.setContent {
            LetheRoot(
                playbackState = NowPlayingUiState(
                    track = track("t1", "Nightfall"),
                    isPlaying = true,
                ),
            )
        }

        compose.onNodeWithTag("mini-player").assertExists()

        compose.onNodeWithTag("nav-queue").performClick()
        compose.onNodeWithTag("queue-screen").assertExists()
        compose.onNodeWithTag("mini-player").assertExists()

        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-screen").assertExists()
        compose.onNodeWithTag("mini-player").assertExists()

        compose.onNodeWithTag("nav-library").performClick()
        compose.onNodeWithTag("mini-player-open").performClick()
        compose.onNodeWithTag("now-playing-screen").assertExists()
        compose.onNodeWithTag("mini-player").assertDoesNotExist()
    }

    @Test
    fun queueTabReturnsToQueueFromNowPlayingOpenedOverQueue() {
        compose.setContent {
            LetheRoot(
                playbackState = NowPlayingUiState(
                    track = track("t1", "Nightfall"),
                    isPlaying = true,
                ),
            )
        }

        compose.onNodeWithTag("nav-queue").performClick()
        compose.onNodeWithTag("queue-screen").assertExists()

        compose.onNodeWithTag("mini-player-open").performClick()
        compose.onNodeWithTag("now-playing-screen").assertExists()

        compose.onNodeWithTag("nav-queue").performClick()
        compose.onNodeWithTag("queue-screen").assertExists()
        compose.onNodeWithTag("now-playing-screen").assertDoesNotExist()

        compose.onNodeWithTag("mini-player-open").performClick()
        compose.onNodeWithTag("nav-stats").performClick()
        compose.onNodeWithTag("stats-screen").assertExists()

        compose.onNodeWithTag("nav-queue").performClick()
        compose.onNodeWithTag("queue-screen").assertExists()
        compose.onNodeWithTag("now-playing-screen").assertDoesNotExist()
    }

    @Test
    fun wideWindowKeepsOnePaneCappedAt640Dp() {
        compose.setContent {
            Box(
                modifier = Modifier
                    .requiredWidth(1000.dp)
                    .requiredHeight(800.dp),
            ) {
                LetheRoot()
            }
        }

        compose.onNodeWithTag("lethe-content").assertWidthIsEqualTo(640.dp)
        compose.onNodeWithTag("library-screen").assertExists()
    }

    private fun track(id: String, title: String) = Track(
        id = id,
        title = title,
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Dream Pop",
        composer = null,
        comment = null,
        durationMs = 222_000L,
        format = AudioFormat.Flac,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "$title.flac",
        filePath = "/tmp/$title.flac",
        fileSize = 1L,
        blobHash = id.padStart(64, '0'),
        artworkHash = null,
        addedAt = 1L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )
}
