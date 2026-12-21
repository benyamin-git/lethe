package dev.benyamin.lethe.a11y

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.download.DownloadErrorKind
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.DownloadItemStatus
import dev.benyamin.lethe.data.download.DownloadOptions
import dev.benyamin.lethe.data.download.PreviewKind
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.ArtistSummary
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.GenreSummary
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.data.playlist.PlaylistDetail
import dev.benyamin.lethe.data.playlist.PlaylistItemUi
import dev.benyamin.lethe.data.recap.Recap
import dev.benyamin.lethe.data.recap.RecapAlbum
import dev.benyamin.lethe.data.recap.RecapArtist
import dev.benyamin.lethe.data.recap.RecapPage
import dev.benyamin.lethe.data.recap.RecapSong
import dev.benyamin.lethe.data.search.SearchResults
import dev.benyamin.lethe.data.stats.HeatmapCell
import dev.benyamin.lethe.data.stats.StatsSummary
import dev.benyamin.lethe.data.stats.TopAlbum
import dev.benyamin.lethe.data.stats.TopArtist
import dev.benyamin.lethe.data.stats.TopGenre
import dev.benyamin.lethe.data.stats.TopTrack
import dev.benyamin.lethe.data.sync.ConflictType
import dev.benyamin.lethe.data.sync.ConflictUi
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.playback.RepeatMode
import dev.benyamin.lethe.ui.conflicts.ConflictInboxActions
import dev.benyamin.lethe.ui.conflicts.ConflictInboxScreen
import dev.benyamin.lethe.ui.conflicts.ConflictInboxUiState
import dev.benyamin.lethe.ui.download.ActiveBatchUi
import dev.benyamin.lethe.ui.download.DownloadActions
import dev.benyamin.lethe.ui.download.DownloadFetchUi
import dev.benyamin.lethe.ui.download.DownloadItemUi
import dev.benyamin.lethe.ui.download.DownloadScreen
import dev.benyamin.lethe.ui.download.DownloadUiState
import dev.benyamin.lethe.ui.download.PreviewEntryUi
import dev.benyamin.lethe.ui.download.PreviewUi
import dev.benyamin.lethe.ui.download.RecentDownloadUi
import dev.benyamin.lethe.ui.library.HomeUiState
import dev.benyamin.lethe.ui.library.LibraryActions
import dev.benyamin.lethe.ui.library.LibraryScreen
import dev.benyamin.lethe.ui.library.LibraryUiState
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.ui.nowplaying.NowPlayingActions
import dev.benyamin.lethe.ui.nowplaying.NowPlayingScreen
import dev.benyamin.lethe.ui.nowplaying.NowPlayingUiState
import dev.benyamin.lethe.ui.playlist.PlaylistActions
import dev.benyamin.lethe.ui.playlist.PlaylistScreen
import dev.benyamin.lethe.ui.queue.QueueActions
import dev.benyamin.lethe.ui.queue.QueueItemUi
import dev.benyamin.lethe.ui.queue.QueueScreen
import dev.benyamin.lethe.ui.queue.QueueUiState
import dev.benyamin.lethe.ui.recap.RecapActions
import dev.benyamin.lethe.ui.recap.YearReviewScreen
import dev.benyamin.lethe.ui.recap.RecapUiState
import dev.benyamin.lethe.ui.search.SearchActions
import dev.benyamin.lethe.ui.search.SearchScreen
import dev.benyamin.lethe.ui.search.SearchUiState
import dev.benyamin.lethe.ui.settings.SettingsActions
import dev.benyamin.lethe.ui.settings.SettingsScreen
import dev.benyamin.lethe.ui.settings.SettingsSyncState
import dev.benyamin.lethe.ui.settings.SettingsUiState
import dev.benyamin.lethe.ui.stats.StatsActions
import dev.benyamin.lethe.ui.stats.StatsScreen
import dev.benyamin.lethe.ui.stats.StatsUiState
import dev.benyamin.lethe.ui.sync.ServerUrlUi
import dev.benyamin.lethe.ui.sync.SyncSetupActions
import dev.benyamin.lethe.ui.sync.SyncSetupScreen
import dev.benyamin.lethe.ui.sync.SyncSetupUiState
import dev.benyamin.lethe.ui.sync.SyncStatus
import dev.benyamin.lethe.ui.tags.BulkEditSheet
import dev.benyamin.lethe.ui.tags.TagEditorActions
import dev.benyamin.lethe.ui.tags.TagEditorScreen
import dev.benyamin.lethe.ui.tags.TagEditorUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import androidx.paging.PagingData
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the same accessibility checks TalkBack depends on across the approved
 * screens. The validator is installed on the Compose rule, so every
 * interaction validates the whole hierarchy: touch targets, labels, contrast,
 * duplicate speakable text and traversal basics.
 */
@RunWith(AndroidJUnit4::class)
class AccessibilityTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun installChecks() {
        compose.enableAccessibilityChecks()
    }

    @Test
    fun libraryHome() {
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = libraryState(tab = LibraryTab.Home),
                    songs = flowOf(PagingData.from(listOf(track("song-1")))),
                    actions = libraryActions(),
                )
            }
        }

        compose.onNodeWithTag("library-home").assertExists()
        validate()
    }

    @Test
    fun songsMultiSelect() {
        compose.setContent {
            LetheTheme {
                LibraryScreen(
                    state = libraryState(tab = LibraryTab.Songs),
                    songs = flowOf(
                        PagingData.from(
                            listOf(track("song-1"), track("song-2", title = "Glass Harbor")),
                        ),
                    ),
                    actions = libraryActions(),
                    selection = SelectionState(
                        active = true,
                        selectedIds = setOf("song-1"),
                    ),
                )
            }
        }

        compose.onNodeWithTag("song-row-song-1").assertExists()
        validate()
    }

    @Test
    fun playlistDetail() {
        val first = track("song-1")
        val second = track("song-2", title = "Glass Harbor")
        val detail = PlaylistDetail(
            summary = playlistSummary(),
            items = listOf(
                PlaylistItemUi("item-1", first, 1.0),
                PlaylistItemUi("item-2", second, 2.0),
            ),
        )

        compose.setContent {
            LetheTheme {
                PlaylistScreen(
                    detail = detail,
                    actions = PlaylistActions(
                        play = {},
                        shuffle = {},
                        playSong = { _, _ -> },
                        rename = { _, _ -> },
                        delete = {},
                    ),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag("playlist-screen").assertExists()
        validate()
    }

    @Test
    fun nowPlaying() {
        compose.setContent {
            LetheTheme {
                NowPlayingScreen(
                    state = NowPlayingUiState(
                        track = track("song-1"),
                        isPlaying = true,
                        positionMs = 84_000L,
                        durationMs = 222_000L,
                        repeat = RepeatMode.All,
                    ),
                    actions = NowPlayingActions(
                        playPause = {},
                        next = {},
                        previous = {},
                        seek = {},
                        toggleShuffle = {},
                        cycleRepeat = {},
                        openTags = {},
                    ),
                )
            }
        }

        compose.onNodeWithTag("now-playing-screen").assertExists()
        validate()
    }

    @Test
    fun queue() {
        compose.setContent {
            LetheTheme {
                QueueScreen(
                    state = QueueUiState(
                        items = listOf(
                            QueueItemUi("q1", track("song-1"), isCurrent = true),
                            QueueItemUi("q2", track("song-2", title = "Glass Harbor"), false),
                        ),
                        currentIndex = 0,
                        isPlaying = true,
                        repeat = RepeatMode.All,
                    ),
                    actions = QueueActions(select = {}),
                )
            }
        }

        compose.onNodeWithTag("queue-item-q1").assertExists()
        validate()
    }

    @Test
    fun tagEditor() {
        val song = track("song-1")

        compose.setContent {
            LetheTheme {
                TagEditorScreen(
                    state = TagEditorUiState(
                        loading = false,
                        track = song,
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        albumArtist = song.albumArtist,
                        year = "2026",
                        trackNo = "1",
                        discNo = "1",
                        genre = song.genre.orEmpty(),
                        dirty = true,
                    ),
                    actions = TagEditorActions(
                        onFieldChanged = { _, _ -> },
                        onArtworkPicked = {},
                        onRemoveArtwork = {},
                        save = {},
                        writeToFile = {},
                    ),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag("tag-screen").assertExists()
        validate()
    }

    @Test
    fun bulkEditSheet() {
        compose.setContent {
            LetheTheme {
                BulkEditSheet(
                    trackCount = 2,
                    busy = false,
                    error = null,
                    onApply = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag("bulk-sheet").assertExists()
        validate()
    }

    @Test
    fun statsDashboard() {
        compose.setContent {
            LetheTheme {
                StatsScreen(
                    state = statsState(),
                    years = listOf(2026, 2025),
                    actions = StatsActions(
                        selectYear = {},
                        selectAllTime = {},
                        openRecap = {},
                    ),
                )
            }
        }

        compose.onNodeWithTag("stats-screen").assertExists()
        validate()
    }

    @Test
    fun yearInReview() {
        val year = 2026
        compose.setContent {
            LetheTheme {
                YearReviewScreen(
                    state = RecapUiState(
                        year = year,
                        loading = false,
                        recap = Recap(
                            year = year,
                            pages = listOf(
                                RecapPage.TotalTime(
                                    year = year,
                                    listeningMs = 42_000_000L,
                                    plays = 480,
                                    artists = 32,
                                    albums = 51,
                                    longestStreakDays = 12,
                                    topArtist = RecapArtist("Aria Dial", 96, 8_400_000L, null),
                                    topSong = RecapSong(
                                        "song-1",
                                        "Nightfall",
                                        "Aria Dial",
                                        42,
                                        null,
                                    ),
                                    topAlbum = RecapAlbum("Glass Harbor", "Aria Dial", 51, null),
                                ),
                                RecapPage.StreakAndSummary(
                                    year = year,
                                    longestStreakDays = 12,
                                    artists = 32,
                                    albums = 51,
                                    plays = 480,
                                ),
                            ),
                        ),
                    ),
                    shareFile = null,
                    onShareHandled = {},
                    actions = RecapActions(),
                )
            }
        }

        compose.onNodeWithTag("recap-screen").assertExists()
        validate()
    }

    @Test
    fun syncSetup() {
        compose.setContent {
            LetheTheme {
                SyncSetupScreen(
                    state = SyncSetupUiState(
                        serverName = "Home server",
                        urls = listOf(ServerUrlUi("http://192.168.1.5:7412", lastWorking = true)),
                        tokenMasked = "••••••••",
                        deviceName = "Pixel 9",
                        status = SyncStatus(
                            online = true,
                            lastSyncAt = 1_760_000_000_000L,
                            deviceCount = 2,
                            storageUsedBytes = 3_200_000_000L,
                            quotaBytes = 20_000_000_000L,
                            conflictCount = 0,
                        ),
                        configured = true,
                    ),
                    actions = SyncSetupActions(
                        back = {},
                        setServerName = {},
                        setDeviceName = {},
                        setToken = {},
                        addUrl = {},
                        removeUrl = {},
                        moveUrlUp = {},
                        moveUrlDown = {},
                        testConnection = {},
                        save = {},
                        confirmInsecureHttp = {},
                        dismissInsecureHttp = {},
                        syncNow = {},
                        openNetwork = {},
                    ),
                )
            }
        }

        compose.onNodeWithTag("sync-setup-screen").assertExists()
        validate()
    }

    @Test
    fun settings() {
        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        librarySize = 1_048_576L,
                        sync = SettingsSyncState(connected = true, serverName = "Home server"),
                        exclusionCount = 1,
                    ),
                    actions = SettingsActions(
                        setTheme = {},
                        setFont = {},
                        setGlass = {},
                        setPauseOnHeadphoneDisconnect = {},
                        setKeepScreenOnInNowPlaying = {},
                        exportDebugLogs = {},
                        rescanLibrary = {},
                        openLibraryData = {},
                        openStatsData = {},
                        openSync = {},
                        openConflicts = {},
                    ),
                )
            }
        }

        compose.onNodeWithTag("settings-screen").assertExists()
        validate()
    }

    @Test
    fun search() {
        compose.setContent {
            LetheTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "night",
                        recent = listOf("moon"),
                        results = SearchResults(
                            songs = listOf(track("song-1")),
                            albums = listOf(albumSummary()),
                            artists = listOf(
                                ArtistSummary("Aria Dial", null, 1, 1),
                            ),
                            genres = listOf(GenreSummary("Dream Pop", 1)),
                        ),
                    ),
                    actions = SearchActions(
                        onQueryChanged = {},
                        onSearchSubmitted = {},
                        clearRecent = {},
                        openResult = {},
                    ),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag("search-screen").assertExists()
        validate()
    }

    @Test
    fun downloadEmpty() {
        compose.setContent {
            LetheTheme {
                DownloadScreen(
                    state = DownloadUiState(),
                    actions = DownloadActions(),
                )
            }
        }

        compose.onNodeWithTag("download-screen").assertExists()
        validate()
    }

    @Test
    fun downloadError() {
        compose.setContent {
            LetheTheme {
                DownloadScreen(
                    state = DownloadUiState(
                        link = "https://www.youtube.com/playlist?list=PLprivate",
                        fetch = DownloadFetchUi.Error(DownloadErrorKind.Unavailable),
                    ),
                    actions = DownloadActions(),
                )
            }
        }

        compose.onNodeWithTag("download-screen").assertExists()
        validate()
    }

    @Test
    fun downloadPreviewOptionsExpanded() {
        compose.setContent {
            LetheTheme {
                DownloadScreen(
                    state = DownloadUiState(
                        link = "https://www.youtube.com/playlist?list=PLnight",
                        fetch = DownloadFetchUi.Preview(
                            PreviewUi(
                                kind = PreviewKind.Playlist,
                                title = "Night Drive Sessions",
                                channel = "Sable FM",
                                thumbnailUrl = null,
                                totalDurationMs = 3_120_000L,
                                skippedUnavailable = 1,
                                expanded = false,
                                entries = listOf(
                                    PreviewEntryUi(
                                        youtubeId = "aaaaaaaaaaa",
                                        title = "Midnight Drive",
                                        artist = "Sable FM",
                                        durationMs = 252_000L,
                                        playlistIndex = 1,
                                        inLibrary = false,
                                        selected = true,
                                    ),
                                    PreviewEntryUi(
                                        youtubeId = "bbbbbbbbbbb",
                                        title = "Paper Sun",
                                        artist = "Oskar Lane",
                                        durationMs = 254_000L,
                                        playlistIndex = 2,
                                        inLibrary = false,
                                        selected = true,
                                    ),
                                    PreviewEntryUi(
                                        youtubeId = "ccccccccccc",
                                        title = "Glass Harbor",
                                        artist = "Aria Dial",
                                        durationMs = 246_000L,
                                        playlistIndex = 3,
                                        inLibrary = true,
                                        selected = false,
                                    ),
                                ),
                                selectedCount = 2,
                                inLibraryCount = 1,
                            ),
                        ),
                        options = DownloadOptions(format = DownloadFormat.M4a, embedTags = true),
                        optionsExpanded = true,
                    ),
                    actions = DownloadActions(),
                )
            }
        }

        compose.onNodeWithTag("download-screen").assertExists()
        validate()
        compose.onNodeWithTag("download-list")
            .performScrollToNode(hasTestTag("download-preview"))
        validate()
        compose.onNodeWithTag("download-list")
            .performScrollToNode(hasTestTag("download-start"))
        validate()
    }

    @Test
    fun downloadActiveFailedAndRecent() {
        compose.setContent {
            LetheTheme {
                DownloadScreen(
                    state = DownloadUiState(
                        activeSummary = ActiveBatchUi(
                            total = 3,
                            done = 0,
                            queued = 1,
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
                                progress = 42,
                                etaSeconds = 120L,
                                error = null,
                            ),
                            DownloadItemUi(
                                id = "failed-1",
                                youtubeId = "bbbbbbbbbbb",
                                title = "Paper Sun",
                                artist = "Oskar Lane",
                                status = DownloadItemStatus.Failed,
                                progress = 12,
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
                                completedAt = 1_000L,
                            ),
                        ),
                    ),
                    actions = DownloadActions(),
                )
            }
        }

        compose.onNodeWithTag("download-screen").assertExists()
        validate()
        compose.onNodeWithTag("download-list")
            .performScrollToNode(hasTestTag("download-active-row-active-1"))
        validate()
        compose.onNodeWithTag("download-list")
            .performScrollToNode(hasTestTag("download-recent-row-recent-1"))
        validate()
    }

    @Test
    fun conflicts() {
        compose.setContent {
            LetheTheme {
                ConflictInboxScreen(
                    state = ConflictInboxUiState(
                        loaded = true,
                        conflicts = listOf(
                            ConflictUi(
                                id = "conflict-1",
                                type = ConflictType.Track,
                                title = "Nightfall",
                                fields = emptyList(),
                                playlistOrder = null,
                                mineDeleted = false,
                                serverDeleted = false,
                                createdAt = 1_760_000_000_000L,
                            ),
                        ),
                    ),
                    actions = ConflictInboxActions(back = {}, open = {}),
                )
            }
        }

        compose.onNodeWithTag("conflicts-screen").assertExists()
        validate()
    }

    /**
     * Assertions do not run the validator; a no-op touch on the root does. It
     * injects no events, so the screen keeps its state.
     */
    private fun validate() {
        compose.waitForIdle()
        compose.onRoot().tryPerformAccessibilityChecks()
    }

    private fun libraryState(tab: LibraryTab) = LibraryUiState(
        selectedTab = tab,
        home = HomeUiState(
            greeting = "Good evening",
            playlists = listOf(playlistSummary()),
            recentlyAdded = listOf(track("song-1")),
        ),
        songCount = 2,
        albums = listOf(albumSummary()),
        artists = listOf(ArtistSummary("Aria Dial", null, 1, 2)),
        genres = listOf(GenreSummary("Dream Pop", 2)),
        playlists = listOf(playlistSummary()),
    )

    private fun libraryActions() = LibraryActions(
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
        createPlaylist = { _, _, _ -> },
    )

    private fun playlistSummary() = PlaylistSummary(
        id = "playlist-1",
        name = "Late Night Drive",
        description = null,
        trackCount = 2,
        totalDurationMs = 444_000L,
        coverHashes = emptyList(),
        updatedAt = 1_000L,
    )

    private fun albumSummary() = AlbumSummary(
        key = "Aria Dial|Glass Harbor",
        title = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        artworkHash = null,
        trackCount = 2,
        totalDurationMs = 444_000L,
    )

    private fun statsState(): StatsUiState {
        val day = LocalDate.of(2026, 12, 7)
        return StatsUiState(
            summary = StatsSummary(
                listeningMs = 42_000_000L,
                plays = 480,
                artists = 32,
                albums = 51,
                currentStreakDays = 4,
                comparisonPercent = 12.5,
                hasEnoughComparisonData = true,
            ),
            topArtists = listOf(TopArtist("Aria Dial", 8_400_000L, 96, null)),
            topAlbums = listOf(TopAlbum("Glass Harbor", 6_200_000L, 51, null)),
            topTracks = listOf(TopTrack("Nightfall", 3_100_000L, 42, null)),
            topGenres = listOf(TopGenre("Dream Pop", 20_000_000L, 300, null)),
            heatmap = listOf(HeatmapCell(day, 1_800_000L)),
        )
    }

    private fun track(
        id: String,
        title: String = "Nightfall",
        artist: String = "Aria Dial",
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = "Glass Harbor",
        albumArtist = artist,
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
        relativePath = "Root/$id.flac",
        filePath = "/music/Root/$id.flac",
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        addedAt = 1_000L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )
}
