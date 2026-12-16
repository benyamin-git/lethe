package dev.benyamin.lethe.ui

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.HiltTestActivity
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.settings.RecentSearchStore
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SearchUiTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var recentSearchStore: RecentSearchStore

    @Before
    fun setUp() {
        hiltRule.inject()
        seedLibrary()
    }

    @Test
    fun typingShowsGroupedResultsAndSubmittedQueriesPersistUntilCleared() {
        compose.setContent { LetheRoot() }

        compose.onNodeWithTag("library-search").performClick()
        compose.onNodeWithTag("search-screen").assertExists()
        compose.onNodeWithText("Search your library").assertExists()

        compose.onNodeWithTag("search-field").performClick()
        compose.onNodeWithTag("search-field").performTextInput("glass")

        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-song-1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("song-row-song-1").assertExists()
        compose.onNodeWithTag("search-results")
            .performScrollToNode(hasTestTag("search-album-Glass Artist|Glass Harbor"))
        compose.onNodeWithTag("search-album-Glass Artist|Glass Harbor").assertExists()
        compose.onNodeWithTag("search-results")
            .performScrollToNode(hasTestTag("search-artist-Glass Artist"))
        compose.onNodeWithTag("search-artist-Glass Artist").assertExists()
        compose.onNodeWithTag("search-results")
            .performScrollToNode(hasTestTag("search-genre-Glass Pop"))
        compose.onNodeWithTag("search-genre-Glass Pop").assertExists()
        compose.onNodeWithTag("search-results")
            .performScrollToNode(hasTestTag("playlist-row-playlist-1"))
        compose.onNodeWithTag("playlist-row-playlist-1").assertExists()

        compose.onNodeWithTag("search-field").performImeAction()
        compose.onNodeWithTag("search-clear").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("recent-search-glass").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("recent-search-glass").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-song-1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("search-clear").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("recent-search-glass").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("search-clear-recent").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("recent-search-glass").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Search your library").assertExists()
    }

    @Test
    fun searchFieldIsFocusedOnFirstOpenButNotAfterReturningFromAResult() {
        compose.setContent { LetheRoot() }

        compose.onNodeWithTag("library-search").performClick()
        compose.onNodeWithTag("search-screen").assertExists()
        compose.onNodeWithTag("search-field").assertIsFocused()

        compose.onNodeWithTag("search-field").performTextInput("glass")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("search-album-Glass Artist|Glass Harbor")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithTag("search-results")
            .performScrollToNode(hasTestTag("search-album-Glass Artist|Glass Harbor"))
        compose.onNodeWithTag("search-album-Glass Artist|Glass Harbor").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("album-screen").fetchSemanticsNodes().isNotEmpty()
        }

        compose.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("search-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("search-field").assertIsNotFocused()
    }

    private fun seedLibrary() = runBlocking {
        recentSearchStore.clear()
        database.trackDao().upsert(
            TrackEntity(
                id = "song-1",
                title = "Glass Song",
                artist = "Glass Artist",
                album = "Glass Harbor",
                albumArtist = "Glass Artist",
                year = 2026,
                trackNo = 1,
                discNo = 1,
                genre = "Glass Pop",
                composer = null,
                comment = null,
                durationMs = 222_000L,
                format = "flac",
                sampleRate = 44_100,
                channels = 2,
                bitRate = 320_000,
                relativePath = "Root/Glass Song.flac",
                filePath = "/music/Root/Glass Song.flac",
                fileSize = 1_000L,
                blobHash = "blob-song-1",
                artworkHash = null,
                importedAt = 1_000L,
                addedAt = 1_000L,
                updatedAt = 1_000L,
                lastPlayedAt = null,
                baseRevision = null,
                dirty = true,
                deletedAt = null,
            ),
        )
        database.playlistDao().upsert(
            PlaylistEntity(
                id = "playlist-1",
                name = "Glass Mix",
                description = null,
                createdAt = 1_000L,
                updatedAt = 1_000L,
                baseRevision = null,
                dirty = true,
                deletedAt = null,
            ),
        )
    }
}
