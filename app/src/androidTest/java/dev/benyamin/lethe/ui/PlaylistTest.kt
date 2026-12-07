package dev.benyamin.lethe.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.paging.PagingData
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.data.playlist.PlaylistDetail
import dev.benyamin.lethe.data.playlist.PlaylistItemUi
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.library.LibraryActions
import dev.benyamin.lethe.ui.library.LibraryScreen
import dev.benyamin.lethe.ui.library.LibraryUiState
import dev.benyamin.lethe.ui.playlist.PlaylistActions
import dev.benyamin.lethe.ui.playlist.PlaylistScreen
import dev.benyamin.lethe.ui.theme.LetheTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistTest {

    @get:Rule
    val compose = createComposeRule()

    private val track = track()

    @Test
    fun creatingPlaylistAddsItToTheTab() {
        var state by mutableStateOf(LibraryUiState(selectedTab = LibraryTab.Playlists))
        var createdName: String? = null

        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = state,
                    songs = flowOf(PagingData.empty()),
                    actions = actions(
                        createPlaylist = { name, description, onCreated ->
                            createdName = name
                            onCreated("playlist-new")
                            state = state.copy(
                                playlists = state.playlists + PlaylistSummary(
                                    id = "playlist-new",
                                    name = name,
                                    description = description.ifBlank { null },
                                    trackCount = 0,
                                    totalDurationMs = 0L,
                                    coverHashes = emptyList(),
                                    updatedAt = 1_000L,
                                ),
                            )
                        },
                    ),
                )
            }
        }

        compose.onNodeWithTag("playlists-new-empty").performClick()
        compose.onNodeWithTag("playlist-name").performTextInput("Late Night Drive")
        compose.onNodeWithTag("playlist-description").performTextInput("Slow synths")
        compose.onNodeWithTag("playlist-save").performClick()

        compose.waitForIdle()
        assertEquals("Late Night Drive", createdName)
        compose.onNodeWithTag("playlist-row-playlist-new").assertExists()
        compose.onNodeWithText("Late Night Drive").assertExists()
    }

    @Test
    fun renameAndDeleteUpdateTheDetailScreen() {
        var detail by mutableStateOf<PlaylistDetail?>(playlistDetail())
        var renamed: Pair<String, String>? = null
        var deleted = false
        var backs = 0

        compose.setContent {
            LetheTheme {
                PlaylistScreen(
                    detail = detail,
                    actions = PlaylistActions(
                        play = {},
                        shuffle = {},
                        playSong = { _, _ -> },
                        rename = { name, description ->
                            renamed = name to description
                            detail = detail?.let { current ->
                                current.copy(
                                    summary = current.summary.copy(
                                        name = name,
                                        description = description.ifBlank { null },
                                    ),
                                )
                            }
                        },
                        delete = {
                            deleted = true
                            detail = null
                        },
                    ),
                    onBack = { backs++ },
                )
            }
        }

        compose.onNodeWithTag("playlist-cover").assertExists()
        compose.onNodeWithTag("playlist-more").performClick()
        compose.onNodeWithTag("playlist-rename").performClick()
        compose.onNodeWithTag("playlist-name").performTextClearance()
        compose.onNodeWithTag("playlist-name").performTextInput("Road Trip")
        compose.onNodeWithTag("playlist-save").performClick()

        compose.waitForIdle()
        assertEquals("Road Trip" to "Long roads", renamed)
        compose.onNodeWithText("Road Trip").assertExists()

        compose.onNodeWithTag("playlist-more").performClick()
        compose.onNodeWithTag("playlist-delete").performClick()
        compose.onNodeWithText(
            "This removes “Road Trip” and its 1 song. The songs stay in your library.",
        ).assertExists()
        compose.onNodeWithTag("playlist-delete-confirm").performClick()

        compose.waitForIdle()
        assertTrue(deleted)
        assertEquals(1, backs)
        compose.onNodeWithText("Playlist not found").assertExists()
    }

    private fun playlistDetail() = PlaylistDetail(
        summary = PlaylistSummary(
            id = "playlist-1",
            name = "Late Night Drive",
            description = "Long roads",
            trackCount = 1,
            totalDurationMs = 222_000L,
            coverHashes = listOf("cover-a"),
            updatedAt = 1_000L,
        ),
        items = listOf(
            PlaylistItemUi(itemId = "item-1", track = track, position = 0.0),
        ),
    )

    private fun actions(
        createPlaylist: (String, String, (String) -> Unit) -> Unit = { _, _, _ -> },
    ) = LibraryActions(
        selectTab = {},
        playSong = { _, _ -> },
        openAlbum = {},
        openArtist = {},
        openGenre = {},
        openPlaylist = {},
        openFolder = {},
        openStats = {},
        openSearch = {},
        openConflicts = {},
        setSongSort = {},
        setSongFilter = {},
        createPlaylist = createPlaylist,
    )

    private fun track() = Track(
        id = "song-1",
        title = "Nightfall",
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 222_000L,
        format = AudioFormat.Flac,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/song-1.flac",
        filePath = "/music/song-1.flac",
        fileSize = 1_000L,
        blobHash = "blob-song-1",
        artworkHash = null,
        addedAt = 1_000L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )
}
