package dev.benyamin.lethe.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.ArtistSummary
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.FolderSummary
import dev.benyamin.lethe.data.library.GenreSummary
import dev.benyamin.lethe.data.library.ImportResult
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.SongFilter
import dev.benyamin.lethe.data.library.SongSort
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.library.HomeUiState
import dev.benyamin.lethe.ui.library.ImportUiState
import dev.benyamin.lethe.ui.library.LibraryActions
import dev.benyamin.lethe.ui.library.LibraryScreen
import dev.benyamin.lethe.ui.library.LibraryUiState
import dev.benyamin.lethe.ui.library.SelectionActions
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.ui.theme.LetheTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryTabsTest {

    @get:Rule
    val compose = createComposeRule()

    private val song = track(id = "song-1", title = "Nightfall", artist = "Aria Dial")
    private val secondSong = track(id = "song-2", title = "Glass Harbor", artist = "Aria Dial")
    private val album = AlbumSummary(
        key = "Aria Dial|Glass Harbor",
        title = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        artworkHash = null,
        trackCount = 1,
        totalDurationMs = 222_000L,
    )
    private val artist = ArtistSummary(
        name = "Aria Dial",
        artworkHash = null,
        albumCount = 1,
        trackCount = 1,
    )
    private val genre = GenreSummary(name = "Rock", trackCount = 1)
    private val playlist = PlaylistSummary(
        id = "playlist-1",
        name = "Late Night Drive",
        description = null,
        trackCount = 1,
        totalDurationMs = 222_000L,
        coverHashes = emptyList(),
        updatedAt = 1_000L,
    )
    private val folder = FolderSummary(
        path = "/music/Root",
        displayName = "Root",
        trackCount = 1,
    )

    @Test
    fun tabsSwitchAndRenderSeededContent() {
        assertEquals(
            listOf(
                "Home",
                "Songs",
                "Favourites",
                "Albums",
                "Artists",
                "Genres",
                "Playlists",
                "Folders",
                "Server",
            ),
            LibraryTab.entries.map { tab -> tab.name },
        )
        var state by mutableStateOf(seededState())
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = state,
                    songs = flowOf(PagingData.from(listOf(song))),
                    actions = actions(selectTab = { tab -> state = state.copy(selectedTab = tab) }),
                )
            }
        }

        compose.onNodeWithTag("library-home").assertExists()
        compose.onNodeWithTag("library-greeting").assertTextEquals("Good evening")

        selectTab(LibraryTab.Songs)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-song-1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("songs-count").assertTextEquals("1 song")

        selectTab(LibraryTab.Albums)
        compose.onNodeWithTag("album-card-Aria Dial|Glass Harbor").assertExists()

        selectTab(LibraryTab.Artists)
        compose.onNodeWithTag("artist-row-Aria Dial").assertExists()

        selectTab(LibraryTab.Genres)
        compose.onNodeWithTag("genre-row-Rock").assertExists()

        selectTab(LibraryTab.Playlists)
        compose.onNodeWithTag("playlist-row-playlist-1").assertExists()

        selectTab(LibraryTab.Folders)
        compose.onNodeWithTag("folder-row-/music/Root").assertExists()

        selectTab(LibraryTab.Server)
        compose.onNodeWithTag("sync-screen").assertExists()
    }

    @Test
    fun emptyLibraryRendersTabEmptyStates() {
        var state by mutableStateOf(LibraryUiState(selectedTab = LibraryTab.Songs))
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = state,
                    songs = emptySongs(),
                    actions = actions(selectTab = { tab -> state = state.copy(selectedTab = tab) }),
                )
            }
        }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("No songs yet").fetchSemanticsNodes().isNotEmpty()
        }

        selectTab(LibraryTab.Favourites)
        compose.onNodeWithText("No favourites yet").assertExists()
        compose.onNodeWithText("Tap the heart on any song to add it here.").assertExists()
        selectTab(LibraryTab.Albums)
        compose.onNodeWithText("No albums yet").assertExists()
        assertTrue(
            compose.onNodeWithText("No albums yet").getUnclippedBoundsInRoot().top > 48.dp,
        )
        selectTab(LibraryTab.Artists)
        compose.onNodeWithText("No artists yet").assertExists()
        assertTrue(
            compose.onNodeWithText("No artists yet").getUnclippedBoundsInRoot().top > 48.dp,
        )
        selectTab(LibraryTab.Genres)
        compose.onNodeWithText("No genres yet").assertExists()
        assertTrue(
            compose.onNodeWithText("No genres yet").getUnclippedBoundsInRoot().top > 48.dp,
        )
        selectTab(LibraryTab.Playlists)
        compose.onNodeWithText("No playlists yet").assertExists()
        selectTab(LibraryTab.Folders)
        compose.onNodeWithText("No folders yet").assertExists()
        assertTrue(
            compose.onNodeWithText("No folders yet").getUnclippedBoundsInRoot().top > 48.dp,
        )
    }

    @Test
    fun songClickForwardsVisibleQueueAndIndex() {
        var playedIds: List<String>? = null
        var playedIndex = -1
        val state = LibraryUiState(selectedTab = LibraryTab.Songs, songCount = 2)

        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = state,
                    songs = flowOf(PagingData.from(listOf(song, secondSong))),
                    actions = actions(
                        playSong = { ids, index ->
                            playedIds = ids
                            playedIndex = index
                        },
                    ),
                )
            }
        }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("song-row-song-2").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("song-row-song-2").performClick()

        assertEquals(listOf("song-1", "song-2"), playedIds)
        assertEquals(1, playedIndex)
    }

    @Test
    fun favouritesTabShowsRowsAndForwardsPlayActions() {
        var state by mutableStateOf(
            seededState(tab = LibraryTab.Favourites).copy(
                favourites = emptyList(),
                favouriteCount = 0,
            ),
        )
        var playedIds: List<String>? = null
        var playedIndex = -1
        var playAll = false
        var shuffleAll = false
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = state,
                    songs = emptySongs(),
                    actions = actions(
                        playSong = { ids, index ->
                            playedIds = ids
                            playedIndex = index
                        },
                        playFavourites = { shuffle ->
                            if (shuffle) {
                                shuffleAll = true
                            } else {
                                playAll = true
                            }
                        },
                    ),
                )
            }
        }

        compose.onNodeWithText("No favourites yet").assertExists()

        state = state.copy(favourites = listOf(secondSong, song), favouriteCount = 2)
        compose.onNodeWithTag("song-row-song-2").assertExists()
        compose.onNodeWithTag("song-row-song-1").assertExists()

        compose.onNodeWithTag("song-row-song-2").performClick()
        assertEquals(listOf("song-2", "song-1"), playedIds)
        assertEquals(0, playedIndex)

        compose.onNodeWithTag("detail-play").performClick()
        compose.onNodeWithTag("detail-shuffle").performClick()
        assertTrue(playAll)
        assertTrue(shuffleAll)
    }

    @Test
    fun homeFavouritesPanelAppearsOnlyWithFavourites() {
        var state by mutableStateOf(seededState())
        var playAll = false
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = state,
                    songs = emptySongs(),
                    actions = actions(
                        selectTab = { tab -> state = state.copy(selectedTab = tab) },
                        playFavourites = { shuffle -> if (!shuffle) playAll = true },
                    ),
                )
            }
        }

        compose.onNodeWithTag("home-favourites").assertDoesNotExist()

        state = state.copy(favouriteCount = 1)
        compose.onNodeWithTag("library-home")
            .performScrollToNode(hasTestTag("home-favourites"))
        compose.onNodeWithTag("home-favourites").assertExists()
        compose.onNodeWithText("1 song").assertExists()

        compose.onNodeWithTag("home-favourites-play").performClick()
        assertTrue(playAll)

        compose.onNodeWithTag("home-favourites-see-all").performClick()
        assertEquals(LibraryTab.Favourites, state.selectedTab)
    }

    @Test
    fun sortAndFilterControlsForwardSelections() {
        var state by mutableStateOf(seededState(tab = LibraryTab.Songs))
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = state,
                    songs = flowOf(PagingData.from(listOf(song))),
                    actions = actions(
                        setSongSort = { sort -> state = state.copy(songSort = sort) },
                        setSongFilter = { filter -> state = state.copy(songFilter = filter) },
                    ),
                )
            }
        }

        compose.onNodeWithTag("songs-sort").performClick()
        compose.onNodeWithTag("songs-sort-album").performClick()
        assertEquals(SongSort.Album, state.songSort)

        compose.onNodeWithTag("songs-filter").performClick()
        compose.onNodeWithTag("filter-genre-Rock").performClick()
        assertEquals(SongFilter(genre = "Rock"), state.songFilter)
        compose.onNodeWithTag("filter-done").performClick()
    }

    @Test
    fun enteringSelectionKeepsScrolledSongVisible() {
        val manySongs = (1..30).map { index ->
            track("song-$index", "Track $index", "Aria Dial")
        }
        var selection by mutableStateOf(SelectionState())
        val state = LibraryUiState(
            selectedTab = LibraryTab.Songs,
            songCount = manySongs.size,
        )
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = state,
                    songs = flowOf(PagingData.from(manySongs)),
                    actions = actions(),
                    selection = selection,
                    selectionActions = SelectionActions(
                        enterSelection = { id ->
                            selection = SelectionState(active = true, selectedIds = setOf(id))
                        },
                        clear = { selection = SelectionState() },
                    ),
                )
            }
        }

        compose.onNodeWithTag("library-songs")
            .performScrollToNode(hasTestTag("song-row-song-25"))
        compose.onNodeWithTag("song-row-song-25").assertIsDisplayed()
        val before = compose.onNodeWithTag("library-songs")
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()
        assertTrue("expected scrolled list", before > 0f)

        compose.onNodeWithTag("song-row-song-25").performTouchInput { longClick() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("selection-header").fetchSemanticsNodes().isNotEmpty()
        }
        val after = compose.onNodeWithTag("library-songs")
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()
        assertTrue("expected selection to keep scroll position", after > 0f)
    }

    @Test
    fun addMusicSheetShowsImportOptionsAndResult() {
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = LibraryUiState(),
                    songs = emptySongs(),
                    actions = actions(),
                    importState = ImportUiState(
                        result = ImportResult(
                            imported = 2,
                            skipped = 1,
                            failed = emptyList(),
                        ),
                    ),
                )
            }
        }

        compose.onNodeWithTag("library-add-music").performClick()
        compose.onNodeWithTag("add-music-sheet").assertExists()
        compose.onNodeWithTag("add-music-result")
            .assertTextEquals("Added 2 songs · skipped 1 duplicates")
        compose.onNodeWithTag("add-music-files").assertExists()
        compose.onNodeWithTag("add-music-folder").assertExists()
    }

    private fun selectTab(tab: LibraryTab) {
        compose.onNodeWithTag("library-tab-${tab.name.lowercase()}")
            .performScrollTo()
            .performClick()
    }

    private fun emptySongs(): Flow<PagingData<Track>> = Pager(
        PagingConfig(pageSize = 20, enablePlaceholders = false),
    ) {
        object : PagingSource<Int, Track>() {
            override fun getRefreshKey(state: PagingState<Int, Track>): Int? = null

            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Track> =
                LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
        }
    }.flow

    private fun seededState(tab: LibraryTab = LibraryTab.Home) = LibraryUiState(
        selectedTab = tab,
        home = HomeUiState(
            greeting = "Good evening",
            playlists = listOf(playlist),
            recentlyAdded = listOf(song),
        ),
        songCount = 1,
        albums = listOf(album),
        artists = listOf(artist),
        genres = listOf(genre),
        playlists = listOf(playlist),
        folders = listOf(folder),
    )

    private fun actions(
        selectTab: (LibraryTab) -> Unit = {},
        playSong: (List<String>, Int) -> Unit = { _, _ -> },
        playFavourites: (Boolean) -> Unit = {},
        setSongSort: (SongSort) -> Unit = {},
        setSongFilter: (SongFilter) -> Unit = {},
    ) = LibraryActions(
        selectTab = selectTab,
        playSong = playSong,
        playFavourites = playFavourites,
        openAlbum = {},
        openArtist = {},
        openGenre = {},
        openPlaylist = {},
        openFolder = {},
        openStats = {},
        openSearch = {},
        openConflicts = {},
        setSongSort = setSongSort,
        setSongFilter = setSongFilter,
        createPlaylist = { _, _, _ -> },
    )

    private fun track(id: String, title: String, artist: String) = Track(
        id = id,
        title = title,
        artist = artist,
        album = "Glass Harbor",
        albumArtist = artist,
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
