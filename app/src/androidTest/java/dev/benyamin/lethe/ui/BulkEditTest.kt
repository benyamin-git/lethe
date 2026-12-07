package dev.benyamin.lethe.ui

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.HiltTestActivity
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.ui.LetheRoot
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BulkEditTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var storage: LibraryStorage

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    /**
     * The Hilt test app shares one database across classes, so these seeded
     * tracks must not leak into later detail and search tests.
     */
    @After
    fun tearDown() = runBlocking {
        database.trackDao().deleteTracks(SEEDED_IDS)
        SEEDED_IDS.forEach { id ->
            storage.fileFor("Bulk/$id.flac").delete()
        }
    }

    @Test
    fun selectingTwoSongsAndBulkSettingTheAlbumUpdatesBoth() {
        seed(
            track(id = "bulk-one", title = "First Light", album = "Old Album"),
            track(id = "bulk-two", title = "Second Wind", album = "Old Album"),
        )
        compose.setContent { LetheRoot() }

        selectSongsTab()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-bulk-one").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("song-row-bulk-one").performTouchInput { longClick() }
        compose.onNodeWithTag("song-row-bulk-two").performClick()
        compose.onNodeWithTag("selection-count").assertTextEquals("2 selected")

        compose.onNodeWithTag("selection-edit").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("bulk-toggle-album").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("bulk-toggle-album").performClick()
        compose.onNodeWithTag("bulk-field-album").performTextInput("New Album")
        compose.onNodeWithTag("bulk-apply").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("selection-header").fetchSemanticsNodes().isEmpty()
        }

        runBlocking {
            val first = checkNotNull(database.trackDao().getById("bulk-one"))
            val second = checkNotNull(database.trackDao().getById("bulk-two"))
            assertEquals("New Album", first.album)
            assertEquals("New Album", second.album)
            assertEquals("First Light", first.title)
            assertEquals("Second Wind", second.title)
        }
    }

    @Test
    fun selectionAlsoWorksOnAlbumTrackLists() {
        seed(
            track(
                id = "detail-one",
                title = "Detail One",
                artist = "Detail Artist",
                album = "Detail Album",
            ),
            track(
                id = "detail-two",
                title = "Detail Two",
                artist = "Detail Artist",
                album = "Detail Album",
            ),
        )
        compose.setContent { LetheRoot() }

        compose.onNodeWithTag("library-tab-albums")
            .performScrollTo()
            .performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("album-card-Detail Artist|Detail Album")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("album-card-Detail Artist|Detail Album").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-detail-one").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("song-row-detail-one").performTouchInput { longClick() }
        compose.onNodeWithTag("selection-bar").assertExists()
        compose.onNodeWithTag("selection-select-all").performClick()
        compose.onNodeWithTag("selection-count").assertTextEquals("2 selected")
        compose.onNodeWithTag("selection-exit").performClick()
        compose.onNodeWithTag("detail-back").assertExists()
    }

    @Test
    fun deletingASelectionRemovesRowsAndMirroredFiles() {
        val firstPath = "Bulk/delete-one.flac"
        val secondPath = "Bulk/delete-two.flac"
        seed(
            track(id = "delete-one", title = "Delete Me", relativePath = firstPath),
            track(id = "delete-two", title = "Delete Me Too", relativePath = secondPath),
        )
        val files = listOf(firstPath, secondPath).map { path ->
            storage.fileFor(path).apply {
                parentFile?.mkdirs()
                writeText("audio")
            }
        }
        files.forEach { file -> assertTrue(file.exists()) }

        compose.setContent { LetheRoot() }
        selectSongsTab()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-delete-one").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("song-row-delete-one").performTouchInput { longClick() }
        compose.onNodeWithTag("song-row-delete-two").performClick()
        compose.onNodeWithTag("selection-delete").performClick()
        compose.onNodeWithTag("delete-everywhere").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("selection-header").fetchSemanticsNodes().isEmpty()
        }

        runBlocking {
            assertNull(database.trackDao().getById("delete-one"))
            assertNull(database.trackDao().getById("delete-two"))
        }
        files.forEach { file -> assertFalse(file.exists()) }
    }

    private fun selectSongsTab() {
        compose.onNodeWithTag("library-tab-songs")
            .performScrollTo()
            .performClick()
    }

    private fun seed(vararg tracks: TrackEntity) = runBlocking {
        database.trackDao().upsertAll(tracks.toList())
    }

    private fun track(
        id: String,
        title: String,
        album: String = "Glass Harbor",
        relativePath: String = "Bulk/$id.flac",
        artist: String = "Aria Dial",
        albumArtist: String = artist,
    ) = TrackEntity(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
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
        relativePath = relativePath,
        filePath = storage.fileFor(relativePath).absolutePath,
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
        val SEEDED_IDS = listOf(
            "bulk-one",
            "bulk-two",
            "detail-one",
            "detail-two",
            "delete-one",
            "delete-two",
        )
    }
}
