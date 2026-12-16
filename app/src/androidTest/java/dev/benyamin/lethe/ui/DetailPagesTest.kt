package dev.benyamin.lethe.ui

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.HiltTestActivity
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.FolderEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.playback.PlaybackController
import dev.benyamin.lethe.playback.QueueRepository
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DetailPagesTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var queueRepository: QueueRepository

    @Inject
    lateinit var playbackController: PlaybackController

    @Before
    fun setUp() {
        hiltRule.inject()
        seedLibrary()
    }

    @Test
    fun detailsOpenFromTheirTabsAndDrivePlayback() {
        compose.setContent { LetheRoot() }

        compose.onNodeWithTag("library-screen").assertExists()

        selectTab("albums")
        compose.onNodeWithTag("album-card-Album Artist|Glass Harbor").performClick()
        compose.onNodeWithTag("album-screen").assertExists()
        compose.onNodeWithTag("song-row-one").assertExists()
        compose.onNodeWithTag("song-row-two").assertExists()

        compose.onNodeWithTag("detail-play").performClick()
        compose.waitUntil(5_000) { queuedIds() == listOf("one", "two") }
        assertFalse(playbackController.state().value.shuffle)

        compose.onNodeWithTag("detail-back").performClick()
        compose.onNodeWithTag("library-screen").assertExists()

        selectTab("artists")
        compose.onNodeWithTag("artist-row-Aria Dial").performClick()
        compose.onNodeWithTag("artist-screen").assertExists()
        compose.onNodeWithTag("album-card-Album Artist|Glass Harbor").assertExists()
        compose.onNodeWithTag("song-row-one").assertExists()

        compose.onNodeWithTag("detail-shuffle").performClick()
        compose.waitUntil(5_000) { playbackController.state().value.shuffle }
        assertTrue(playbackController.state().value.shuffle)

        compose.onNodeWithTag("detail-back").performClick()

        selectTab("genres")
        compose.onNodeWithTag("genre-row-Rock").performClick()
        compose.onNodeWithTag("genre-screen").assertExists()
        compose.onNodeWithTag("song-row-two").assertExists()
        compose.onNodeWithTag("detail-back").performClick()

        selectTab("folders")
        compose.onNodeWithTag("folder-row-Root").performClick()
        compose.onNodeWithTag("folder-screen").assertExists()
        compose.onNodeWithTag("folder-row-Root/Sub").performClick()
        compose.onNodeWithTag("folder-screen").assertExists()
        compose.onNodeWithTag("song-row-one").assertExists()

        compose.onNodeWithTag("song-row-two").performClick()
        compose.waitUntil(5_000) { queuedIds() == listOf("one", "two") }
    }

    @Test
    fun selectingASubfolderInsideAFolderPageSelectsItsTracks() {
        compose.setContent { LetheRoot() }

        selectTab("folders")
        compose.onNodeWithTag("folder-row-Root").performClick()
        compose.onNodeWithTag("folder-screen").assertExists()

        compose.onNodeWithTag("folder-row-Root/Sub").performTouchInput { longClick() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("selection-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("selection-count").assertTextEquals("2 selected")

        compose.onNodeWithTag("folder-row-Root/Sub").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("selection-header").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("folder-screen").assertExists()
    }

    @Test
    fun artistSelectionKeepsAlbumCards() {
        compose.setContent { LetheRoot() }

        selectTab("artists")
        compose.onNodeWithTag("artist-row-Aria Dial").performClick()
        compose.onNodeWithTag("artist-screen").assertExists()

        compose.onNodeWithTag("song-row-one").performScrollTo().performTouchInput { longClick() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("selection-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("artist-tracks")
            .performScrollToNode(hasTestTag("album-card-Album Artist|Glass Harbor"))
        compose.onNodeWithTag("album-card-Album Artist|Glass Harbor").assertExists()
    }

    private fun selectTab(tab: String) {
        compose.onNodeWithTag("library-tab-$tab")
            .performScrollTo()
            .performClick()
    }

    private fun queuedIds(): List<String> = runBlocking {
        queueRepository.entries().map { entry -> entry.track.id }
    }

    private fun seedLibrary() = runBlocking {
        database.trackDao().upsertAll(
            listOf(
                track(id = "one", title = "First Light", trackNo = 1),
                track(id = "two", title = "Second Wind", trackNo = 2),
            ),
        )
        database.folderDao().upsertAll(
            listOf(
                FolderEntity(
                    path = "Root",
                    importRoot = "Root",
                    relativePath = "",
                    displayName = "Root",
                    trackCount = 0,
                ),
                FolderEntity(
                    path = "Root/Sub",
                    importRoot = "Root",
                    relativePath = "Sub",
                    displayName = "Sub",
                    trackCount = 2,
                ),
            ),
        )
    }

    private fun track(id: String, title: String, trackNo: Int): TrackEntity = TrackEntity(
        id = id,
        title = title,
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Album Artist",
        year = 2026,
        trackNo = trackNo,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 320_000,
        relativePath = "Root/Sub/$id.flac",
        filePath = "/music/Root/Sub/$id.flac",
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
}
