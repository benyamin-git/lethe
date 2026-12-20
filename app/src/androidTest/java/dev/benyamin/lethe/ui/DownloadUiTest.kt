package dev.benyamin.lethe.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.download.DownloadErrorKind
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.DownloadItemStatus
import dev.benyamin.lethe.data.download.DownloadOptions
import dev.benyamin.lethe.data.download.PreviewKind
import dev.benyamin.lethe.ui.download.ActiveBatchUi
import dev.benyamin.lethe.ui.download.CompletionBatchUi
import dev.benyamin.lethe.ui.download.DownloadActions
import dev.benyamin.lethe.ui.download.DownloadFetchUi
import dev.benyamin.lethe.ui.download.DownloadItemUi
import dev.benyamin.lethe.ui.download.DownloadScreen
import dev.benyamin.lethe.ui.download.DownloadUiState
import dev.benyamin.lethe.ui.download.PreviewEntryUi
import dev.benyamin.lethe.ui.download.PreviewUi
import dev.benyamin.lethe.ui.download.RecentDownloadUi
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val playlistUrl = "https://www.youtube.com/playlist?list=PLnight-drive-sessions"

    @Test
    fun emptyStateShowsDisabledFetchOptionsAndRecentEmptyState() {
        val recorded = RecordingActions()
        compose.setContent {
            LetheTheme(mode = ThemeMode.Dark) {
                DownloadScreen(
                    state = DownloadUiState(),
                    actions = recorded.actions,
                )
            }
        }

        compose.onNodeWithTag("download-screen").assertIsDisplayed()
        compose.onNodeWithTag("download-link").assertIsDisplayed()
        compose.onNodeWithTag("download-fetch").assertIsNotEnabled()
        compose.onNodeWithText("Nothing downloaded yet").assertIsDisplayed()
        compose.onNodeWithText("Finished downloads will show up here.").assertIsDisplayed()

        compose.onNodeWithTag("download-options-toggle").performClick()
        assertTrue("toggleOptions" in recorded.calls)
        compose.onNodeWithTag("download-link").performTextInput(playlistUrl)
        assertEquals(playlistUrl, recorded.setLinkValues.single())
    }

    @Test
    fun errorStateShowsMappedMessageAndRetryClearAndRecentClear() {
        val recorded = RecordingActions()
        compose.setContent {
            LetheTheme(mode = ThemeMode.Dark) {
                DownloadScreen(
                    state = DownloadUiState(
                        link = playlistUrl,
                        fetch = DownloadFetchUi.Error(DownloadErrorKind.Unavailable),
                        recent = listOf(
                            RecentDownloadUi(
                                id = "recent-1",
                                trackId = "track-1",
                                title = "Midnight Drive",
                                artist = "Sable FM",
                                artworkHash = null,
                                completedAt = System.currentTimeMillis(),
                            ),
                        ),
                    ),
                    actions = recorded.actions,
                )
            }
        }

        compose.onNodeWithText(
            "Couldn't read that link. It may be private, age-restricted or unavailable.",
        ).assertIsDisplayed()
        compose.onNodeWithTag("download-fetch").assertIsEnabled().performClick()
        assertTrue("retryFetch" in recorded.calls)
        compose.onNodeWithTag("download-clear-link").performClick()
        assertTrue("clearLink" in recorded.calls)
        compose.onNodeWithTag("download-recent-row-recent-1").assertIsDisplayed()
        compose.onNodeWithTag("download-clear-recent").performClick()
        assertTrue("clearRecent" in recorded.calls)
    }

    @Test
    fun previewShowsInLibraryRowDisabledAndAllSelectionAndOptionActions() {
        val recorded = RecordingActions()
        val entries = listOf(
            previewEntry("aaaaaaaaaaa", "Midnight Drive", true, false, 1),
            previewEntry("bbbbbbbbbbb", "Paper Sun", true, false, 2),
            previewEntry("ccccccccccc", "Glass Harbor", false, true, 3),
            previewEntry("ddddddddddd", "Static Bloom", true, false, 4),
        )
        compose.setContent {
            LetheTheme(mode = ThemeMode.Dark) {
                DownloadScreen(
                    state = DownloadUiState(
                        link = playlistUrl,
                        fetch = DownloadFetchUi.Preview(
                            PreviewUi(
                                kind = PreviewKind.Playlist,
                                title = "Night Drive Sessions",
                                channel = "Sable FM",
                                thumbnailUrl = null,
                                totalDurationMs = 3_120_000L,
                                skippedUnavailable = 1,
                                expanded = false,
                                entries = entries,
                                selectedCount = 3,
                                inLibraryCount = 1,
                            ),
                        ),
                        options = DownloadOptions(format = DownloadFormat.Opus, embedTags = false),
                        optionsExpanded = true,
                    ),
                    actions = recorded.actions,
                )
            }
        }

        scrollToTag("download-preview")
        compose.onNodeWithTag("download-preview").assertIsDisplayed()
        compose.onNodeWithText("Night Drive Sessions").assertIsDisplayed()
        scrollToText("4 tracks · 52 min")
        compose.onNodeWithText("4 tracks · 52 min").assertIsDisplayed()
        scrollToText("1 unavailable track skipped")
        compose.onNodeWithText("1 unavailable track skipped").assertIsDisplayed()
        scrollToTag("download-select-all")
        val selectedLabel = "3 of 4 selected · 1 in library"
        try {
            compose.onNodeWithText(selectedLabel).assertIsDisplayed()
        } catch (error: AssertionError) {
            val node = compose.onNodeWithText(selectedLabel).fetchSemanticsNode()
            val button = compose.onNodeWithTag("download-select-all").fetchSemanticsNode()
            val panel = compose.onNodeWithTag("download-preview").fetchSemanticsNode()
            val list = compose.onNodeWithTag("download-list").fetchSemanticsNode()
            val root = compose.onRoot().fetchSemanticsNode()
            throw AssertionError(
                "${error.message} | node root=${node.boundsInRoot} window=${node.boundsInWindow} " +
                    "pos=${node.positionInRoot} size=${node.size} placed=${node.layoutInfo.isPlaced} | " +
                    "button root=${button.boundsInRoot} window=${button.boundsInWindow} | " +
                    "panel root=${panel.boundsInRoot} | list root=${list.boundsInRoot} | " +
                    "root=${root.boundsInRoot}/${root.boundsInWindow}",
                error,
            )
        }
        compose.onNodeWithTag("download-select-all").performClick()
        assertTrue("toggleSelectAll" in recorded.calls)

        scrollToTag("download-entry-ccccccccccc")
        compose.onNodeWithTag("download-entry-ccccccccccc").assertIsNotEnabled()
        compose.onNodeWithTag("download-entry-ccccccccccc").performClick()
        assertFalse(recorded.toggleEntryValues.contains("ccccccccccc"))

        scrollToTag("download-entry-aaaaaaaaaaa")
        compose.onNodeWithTag("download-entry-aaaaaaaaaaa").performClick()
        assertEquals(listOf("aaaaaaaaaaa"), recorded.toggleEntryValues)

        scrollToTag("download-format-m4a")
        compose.onNodeWithTag("download-format-m4a").performClick()
        assertEquals(DownloadFormat.M4a, recorded.formats.single())
        scrollToTag("download-embed-tags")
        compose.onNodeWithTag("download-embed-tags").performClick()
        assertEquals(listOf(true), recorded.embedValues)

        scrollToTag("download-show-all")
        compose.onNodeWithTag("download-show-all").performClick()
        assertTrue("toggleExpanded" in recorded.calls)
        scrollToTag("download-start")
        compose.onNodeWithTag("download-start").assertIsEnabled().performClick()
        assertTrue("startDownload" in recorded.calls)
    }

    private fun scrollToTag(tag: String) {
        compose.onNodeWithTag("download-list").performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performScrollTo()
    }

    private fun scrollToText(text: String) {
        compose.onNodeWithTag("download-list").performScrollToNode(hasText(text))
        compose.onNodeWithText(text).performScrollTo()
    }

    @Test
    fun activeRowsShowProgressFailedRetryCancelAndDownloadedSummary() {
        val recorded = RecordingActions()
        var state by mutableStateOf(
            DownloadUiState(
                activeSummary = ActiveBatchUi(
                    total = 2,
                    done = 0,
                    queued = 0,
                    progress = 30,
                    etaSeconds = 120L,
                ),
                active = listOf(
                    DownloadItemUi(
                        id = "active-1",
                        youtubeId = "aaaaaaaaaaa",
                        title = "Midnight Drive",
                        artist = "Sable FM",
                        status = DownloadItemStatus.Downloading,
                        progress = 30,
                        etaSeconds = 120L,
                        error = null,
                    ),
                    DownloadItemUi(
                        id = "failed-1",
                        youtubeId = "bbbbbbbbbbb",
                        title = "Paper Sun",
                        artist = "Oskar Lane",
                        status = DownloadItemStatus.Failed,
                        progress = 0,
                        etaSeconds = null,
                        error = DownloadErrorKind.Storage,
                    ),
                ),
                recent = listOf(
                    RecentDownloadUi(
                        id = "recent-1",
                        trackId = "track-1",
                        title = "Glass Horizon",
                        artist = "Vela Nights",
                        artworkHash = null,
                        completedAt = System.currentTimeMillis(),
                    ),
                ),
            ),
        )
        compose.setContent {
            LetheTheme(mode = ThemeMode.Dark) {
                DownloadScreen(state = state, actions = recorded.actions)
            }
        }

        compose.onNodeWithTag("download-active-row-active-1").assertIsDisplayed()
        compose.onNodeWithText("Not enough storage. Free up space and try again.")
            .assertIsDisplayed()
        compose.onNodeWithTag("download-list")
            .performScrollToNode(hasTestTag("download-retry-failed-1"))
        compose.onNodeWithTag("download-retry-failed-1").performClick()
        assertEquals(listOf("failed-1"), recorded.retryItemValues)
        compose.onNodeWithTag("download-cancel-active-1").performClick()
        assertEquals(listOf("active-1"), recorded.cancelItemValues)
        compose.onNodeWithTag("download-cancel-all").performClick()
        assertTrue("cancelAll" in recorded.calls)

        state = state.copy(
            active = emptyList(),
            activeSummary = null,
            completionSummary = CompletionBatchUi(
                tracksAdded = 11,
                title = "Night Drive Sessions",
                embedTags = true,
            ),
        )
        compose.waitForIdle()
        compose.onNodeWithTag("download-downloaded-summary").assertIsDisplayed()
        compose.onNodeWithText("11 tracks added").assertIsDisplayed()
        compose.onNodeWithText(
            "Night Drive Sessions · tags and cover art embedded",
        ).assertIsDisplayed()
    }

    private fun previewEntry(
        youtubeId: String,
        title: String,
        selected: Boolean,
        inLibrary: Boolean,
        playlistIndex: Int,
    ) = PreviewEntryUi(
        youtubeId = youtubeId,
        title = title,
        artist = "Sable FM",
        durationMs = 180_000L,
        playlistIndex = playlistIndex,
        inLibrary = inLibrary,
        selected = selected,
    )

    private class RecordingActions {
        val calls = mutableListOf<String>()
        val setLinkValues = mutableListOf<String>()
        val toggleEntryValues = mutableListOf<String>()
        val retryItemValues = mutableListOf<String>()
        val cancelItemValues = mutableListOf<String>()
        val formats = mutableListOf<DownloadFormat>()
        val embedValues = mutableListOf<Boolean>()

        val actions = DownloadActions(
            back = { calls += "back" },
            setLink = { value -> setLinkValues += value },
            fetch = { calls += "fetch" },
            retryFetch = { calls += "retryFetch" },
            clearLink = { calls += "clearLink" },
            toggleOptions = { calls += "toggleOptions" },
            setFormat = { format -> formats += format },
            setEmbedTags = { enabled -> embedValues += enabled },
            toggleExpanded = { calls += "toggleExpanded" },
            toggleEntry = { id -> toggleEntryValues += id },
            toggleSelectAll = { calls += "toggleSelectAll" },
            startDownload = { calls += "startDownload" },
            cancelItem = { id -> cancelItemValues += id },
            retryItem = { id -> retryItemValues += id },
            cancelAll = { calls += "cancelAll" },
            clearRecent = { calls += "clearRecent" },
        )
    }
}
