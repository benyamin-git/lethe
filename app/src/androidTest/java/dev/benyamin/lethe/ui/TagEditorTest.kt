package dev.benyamin.lethe.ui

import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.HiltTestActivity
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.data.tags.MAX_ARTWORK_BYTES
import dev.benyamin.lethe.data.tags.validateArtwork
import dev.benyamin.lethe.navigation.Destination
import dev.benyamin.lethe.navigation.LetheNavHost
import dev.benyamin.lethe.ui.tags.TagEditorActions
import dev.benyamin.lethe.ui.tags.TagEditorError
import dev.benyamin.lethe.ui.tags.TagEditorScreen
import dev.benyamin.lethe.ui.tags.TagEditorUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TagEditorTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var database: LetheDatabase

    private lateinit var navController: NavHostController

    @Before
    fun setUp() {
        hiltRule.inject()
        seedTrack()
    }

    @Test
    fun editedTitleSurvivesSaveAndReopen() {
        compose.setContent {
            navController = rememberNavController()
            LetheTheme {
                LetheNavHost(
                    navController = navController,
                    startDestination = Destination.Library.route,
                )
            }
        }
        openEditor()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("tag-field-title").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tag-field-title").assertTextContains("Original Title")

        compose.onNodeWithTag("tag-field-title").performTextClearance()
        compose.onNodeWithTag("tag-field-title").performTextInput("Edited Title")
        hideKeyboard()
        compose.onNodeWithTag("tag-save").performClick()

        compose.waitUntil(5_000) {
            runBlocking { database.trackDao().getById(TRACK_ID)?.title } == "Edited Title"
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("tag-screen").fetchSemanticsNodes().isEmpty()
        }

        openEditor()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("tag-field-title").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tag-field-title").assertTextContains("Edited Title")
    }

    @Test
    fun oversizedArtworkShowsAnInlineError() {
        val oversized = pngBytes() + ByteArray(MAX_ARTWORK_BYTES)
        val track = runBlocking { database.trackDao().getById(TRACK_ID)!!.toTrack() }

        compose.setContent {
            val validation = validateArtwork(oversized)
            LetheTheme {
                TagEditorScreen(
                    state = TagEditorUiState(
                        loading = false,
                        track = track,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        albumArtist = track.albumArtist,
                        artworkError = if (validation.isFailure) {
                            TagEditorError.ArtworkType
                        } else {
                            null
                        },
                    ),
                    actions = TagEditorActions(
                        onFieldChanged = { _, _ -> },
                        onArtworkPicked = {},
                        onRemoveArtwork = {},
                        save = {},
                    ),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag("tag-artwork-error").assertExists()
        compose.onNodeWithText("Choose a JPEG or PNG image up to 10 MB.").assertExists()
        compose.onNodeWithTag("tag-screen").assertExists()
    }

    private fun openEditor() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            navController.navigate(Destination.TagEditor(TRACK_ID).route)
        }
        compose.waitForIdle()
    }

    private fun hideKeyboard() {
        val imm = compose.activity.getSystemService(InputMethodManager::class.java)
        compose.activity.runOnUiThread {
            imm.hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
        }
        compose.waitForIdle()
    }

    private fun seedTrack() = runBlocking {
        database.trackDao().upsert(
            TrackEntity(
                id = TRACK_ID,
                title = "Original Title",
                artist = "Aria Dial",
                album = "Glass Harbor",
                albumArtist = "Aria Dial",
                year = 2026,
                trackNo = 4,
                discNo = 1,
                genre = "Dream Pop",
                composer = null,
                comment = null,
                durationMs = 222_000L,
                format = "flac",
                sampleRate = 44_100,
                channels = 2,
                bitRate = 900_000,
                relativePath = "Root/Original Title.flac",
                filePath = "/music/Root/Original Title.flac",
                fileSize = 1_000L,
                blobHash = "blob-tag-track",
                artworkHash = null,
                importedAt = 500L,
                addedAt = 600L,
                updatedAt = 700L,
                lastPlayedAt = null,
                baseRevision = null,
                dirty = false,
                deletedAt = null,
            ),
        )
    }

    private fun pngBytes(): ByteArray = byteArrayOf(
        0x89.toByte(),
        0x50,
        0x4E,
        0x47,
        0x0D,
        0x0A,
        0x1A,
        0x0A,
        0x11,
        0x22,
        0x33,
    )

    private companion object {
        const val TRACK_ID = "tag-track"
    }
}
