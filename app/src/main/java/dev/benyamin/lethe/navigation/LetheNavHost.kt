package dev.benyamin.lethe.navigation

import android.animation.ValueAnimator
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import dev.benyamin.lethe.navigation.ALBUM_ROUTE
import dev.benyamin.lethe.navigation.ARTIST_ROUTE
import dev.benyamin.lethe.navigation.CONFLICT_DETAIL_ROUTE
import dev.benyamin.lethe.navigation.CONFLICT_ID_ARG
import dev.benyamin.lethe.navigation.FOLDER_ROUTE
import dev.benyamin.lethe.navigation.GENRE_ROUTE
import dev.benyamin.lethe.navigation.LIBRARY_TAB_KEY
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.navigation.PLAYLIST_ROUTE
import dev.benyamin.lethe.navigation.TAG_EDITOR_ROUTE
import dev.benyamin.lethe.navigation.YEAR_REVIEW_ROUTE
import dev.benyamin.lethe.navigation.YEAR_REVIEW_YEAR_ARG
import dev.benyamin.lethe.ui.conflicts.ConflictDetailActions
import dev.benyamin.lethe.ui.conflicts.ConflictDetailScreen
import dev.benyamin.lethe.ui.conflicts.ConflictDetailViewModel
import dev.benyamin.lethe.ui.conflicts.ConflictInboxActions
import dev.benyamin.lethe.ui.conflicts.ConflictInboxScreen
import dev.benyamin.lethe.ui.conflicts.ConflictInboxViewModel
import dev.benyamin.lethe.ui.detail.AlbumScreen
import dev.benyamin.lethe.ui.detail.AlbumViewModel
import dev.benyamin.lethe.ui.detail.ArtistScreen
import dev.benyamin.lethe.ui.detail.ArtistViewModel
import dev.benyamin.lethe.ui.detail.DetailActions
import dev.benyamin.lethe.ui.detail.FolderScreen
import dev.benyamin.lethe.ui.detail.FolderViewModel
import dev.benyamin.lethe.ui.detail.GenreScreen
import dev.benyamin.lethe.ui.detail.GenreViewModel
import dev.benyamin.lethe.ui.library.LibraryActions
import dev.benyamin.lethe.ui.library.LibraryScreen
import dev.benyamin.lethe.ui.library.LibraryViewModel
import dev.benyamin.lethe.ui.library.SelectionActions
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.ui.nowplaying.NowPlayingActions
import dev.benyamin.lethe.ui.nowplaying.NowPlayingScreen
import dev.benyamin.lethe.ui.nowplaying.NowPlayingViewModel
import dev.benyamin.lethe.ui.onboarding.OnboardingActions
import dev.benyamin.lethe.ui.onboarding.OnboardingScreen
import dev.benyamin.lethe.ui.onboarding.OnboardingViewModel
import dev.benyamin.lethe.ui.playlist.PlaylistActions
import dev.benyamin.lethe.ui.playlist.PlaylistScreen
import dev.benyamin.lethe.ui.playlist.PlaylistViewModel
import dev.benyamin.lethe.ui.queue.QueueActions
import dev.benyamin.lethe.ui.queue.QueueScreen
import dev.benyamin.lethe.ui.queue.QueueViewModel
import dev.benyamin.lethe.ui.recap.RecapActions
import dev.benyamin.lethe.ui.recap.RecapViewModel
import dev.benyamin.lethe.ui.recap.YearReviewScreen
import dev.benyamin.lethe.ui.search.SearchActions
import dev.benyamin.lethe.ui.search.SearchScreen
import dev.benyamin.lethe.ui.search.SearchTarget
import dev.benyamin.lethe.ui.search.SearchViewModel
import dev.benyamin.lethe.ui.settings.AboutScreen
import dev.benyamin.lethe.ui.settings.AboutViewModel
import dev.benyamin.lethe.ui.settings.DataActions
import dev.benyamin.lethe.ui.settings.DataScreen
import dev.benyamin.lethe.ui.settings.DataViewModel
import dev.benyamin.lethe.ui.settings.LibraryDataScreen
import dev.benyamin.lethe.ui.settings.LibraryDataViewModel
import dev.benyamin.lethe.ui.settings.SettingsActions
import dev.benyamin.lethe.ui.settings.SettingsScreen
import dev.benyamin.lethe.ui.settings.SettingsViewModel
import dev.benyamin.lethe.ui.settings.StatsDataScreen
import dev.benyamin.lethe.ui.settings.StatsDataViewModel
import dev.benyamin.lethe.ui.stats.StatsActions
import dev.benyamin.lethe.ui.stats.StatsScreen
import dev.benyamin.lethe.ui.stats.StatsViewModel
import dev.benyamin.lethe.ui.sync.ExclusionsScreen
import dev.benyamin.lethe.ui.sync.NetworkSettingsActions
import dev.benyamin.lethe.ui.sync.NetworkSettingsScreen
import dev.benyamin.lethe.ui.sync.NetworkSettingsViewModel
import dev.benyamin.lethe.ui.sync.StorageActions
import dev.benyamin.lethe.ui.sync.StorageScreen
import dev.benyamin.lethe.ui.sync.StorageViewModel
import dev.benyamin.lethe.ui.sync.SyncSetupActions
import dev.benyamin.lethe.ui.sync.SyncSetupScreen
import dev.benyamin.lethe.ui.sync.SyncViewModel
import dev.benyamin.lethe.ui.tags.TagEditorActions
import dev.benyamin.lethe.ui.tags.TagEditorScreen
import dev.benyamin.lethe.ui.tags.TagEditorViewModel
import kotlinx.coroutines.launch

private fun syncSetupActions(
    viewModel: SyncViewModel,
    onOpenNetwork: () -> Unit,
    onOpenConflicts: () -> Unit,
    onOpenConflict: (String) -> Unit,
    onOpenStorage: () -> Unit,
    onOpenExclusions: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onBack: () -> Unit = {},
): SyncSetupActions = SyncSetupActions(
    back = onBack,
    setServerName = viewModel::setServerName,
    setDeviceName = viewModel::setDeviceName,
    setToken = viewModel::setToken,
    addUrl = viewModel::addUrl,
    removeUrl = viewModel::removeUrl,
    moveUrlUp = viewModel::moveUrlUp,
    moveUrlDown = viewModel::moveUrlDown,
    testConnection = viewModel::testConnection,
    save = viewModel::save,
    confirmInsecureHttp = viewModel::confirmInsecureHttp,
    dismissInsecureHttp = viewModel::dismissInsecureHttp,
    syncNow = viewModel::syncNow,
    downloadAll = viewModel::downloadAll,
    downloadRef = viewModel::downloadRef,
    cancelSync = viewModel::cancelSync,
    pauseDownloads = viewModel::pauseDownloads,
    refresh = viewModel::refresh,
    discardChanges = viewModel::discardChanges,
    excludeTrack = viewModel::excludeTrack,
    restoreExclusions = viewModel::restoreExclusions,
    openStorage = onOpenStorage,
    openExclusions = onOpenExclusions,
    openAlbum = onOpenAlbum,
    openNetwork = onOpenNetwork,
    openConflicts = onOpenConflicts,
    openConflict = onOpenConflict,
)

@Composable
fun LetheNavHost(
    navController: NavHostController,
    startDestination: String,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
    folderMarks: Map<String, Set<String>> = emptyMap(),
    onMergeTrack: (String) -> Unit = {},
    onDeleteTrack: (String) -> Unit = {},
    onToggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
) {
    // Compose animations already follow the system duration scale, but a zero
    // scale should skip route transitions entirely rather than snap a fade.
    val reduceMotion = !ValueAnimator.areAnimatorsEnabled()
    val routeEnter = if (reduceMotion) EnterTransition.None else fadeIn(tween(180))
    val routeExit = if (reduceMotion) ExitTransition.None else fadeOut(tween(140))

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { routeEnter },
        exitTransition = { routeExit },
        popEnterTransition = { routeEnter },
        popExitTransition = { routeExit },
    ) {
        composable(Destination.Library.route) {
            val viewModel: LibraryViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val importState by viewModel.importState.collectAsStateWithLifecycle()
            val syncViewModel: SyncViewModel = hiltViewModel()
            val syncState by syncViewModel.state.collectAsStateWithLifecycle()

            LibraryScreen(
                state = state,
                songs = viewModel.songs,
                actions = LibraryActions(
                    selectTab = viewModel::selectTab,
                    playSong = viewModel::playSong,
                    playFavourites = viewModel::playFavourites,
                    openAlbum = { key ->
                        navController.navigate(Destination.Album(key).route) {
                            launchSingleTop = true
                        }
                    },
                    openArtist = { name ->
                        navController.navigate(Destination.Artist(name).route) {
                            launchSingleTop = true
                        }
                    },
                    openGenre = { name ->
                        navController.navigate(Destination.Genre(name).route) {
                            launchSingleTop = true
                        }
                    },
                    openPlaylist = { id ->
                        navController.navigate(Destination.Playlist(id).route) {
                            launchSingleTop = true
                        }
                    },
                    openFolder = { path ->
                        navController.navigate(Destination.Folder(path).route)
                    },
                    openStats = {
                        navController.navigate(Destination.Stats.route) {
                            launchSingleTop = true
                        }
                    },
                    openSearch = {
                        navController.navigate(Destination.Search.route) {
                            launchSingleTop = true
                        }
                    },
                    openConflicts = {
                        navController.navigate(Destination.Conflicts.route) {
                            launchSingleTop = true
                        }
                    },
                    setSongSort = viewModel::setSongSort,
                    setSongFilter = viewModel::setSongFilter,
                    createPlaylist = viewModel::createPlaylist,
                    openMerge = onMergeTrack,
                    toggleFavourite = onToggleFavourite,
                    importFiles = viewModel::importFiles,
                    importFolder = viewModel::importFolder,
                    clearImportResult = viewModel::clearImportResult,
                ),
                selection = selection,
                selectionActions = selectionActions,
                folderMarks = folderMarks,
                importState = importState,
                serverState = syncState,
                serverActions = syncSetupActions(
                    viewModel = syncViewModel,
                    onOpenNetwork = {
                        navController.navigate(Destination.NetworkSettings.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenConflicts = {
                        navController.navigate(Destination.Conflicts.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenConflict = { id ->
                        navController.navigate(Destination.ConflictDetail(id).route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenStorage = {
                        navController.navigate(Destination.Storage.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenExclusions = {
                        navController.navigate(Destination.Exclusions.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenAlbum = { key ->
                        navController.navigate(Destination.Album(key).route)
                    },
                ),
            )
        }
        composable(ALBUM_ROUTE) {
            val viewModel: AlbumViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            AlbumScreen(
                state = state,
                actions = DetailActions(
                    play = viewModel::play,
                    shuffle = viewModel::shuffle,
                    playSong = viewModel::playSong,
                    toggleFavourite = onToggleFavourite,
                ),
                onBack = { navController.popBackStack() },
                selection = selection,
                selectionActions = selectionActions,
            )
        }
        composable(ARTIST_ROUTE) {
            val viewModel: ArtistViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            ArtistScreen(
                state = state,
                actions = DetailActions(
                    play = viewModel::play,
                    shuffle = viewModel::shuffle,
                    playSong = viewModel::playSong,
                    openAlbum = { key ->
                        navController.navigate(Destination.Album(key).route) {
                            launchSingleTop = true
                        }
                    },
                    toggleFavourite = onToggleFavourite,
                ),
                onBack = { navController.popBackStack() },
                selection = selection,
                selectionActions = selectionActions,
            )
        }
        composable(GENRE_ROUTE) {
            val viewModel: GenreViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            GenreScreen(
                state = state,
                actions = DetailActions(
                    play = viewModel::play,
                    shuffle = viewModel::shuffle,
                    playSong = viewModel::playSong,
                    toggleFavourite = onToggleFavourite,
                ),
                onBack = { navController.popBackStack() },
                selection = selection,
                selectionActions = selectionActions,
            )
        }
        composable(FOLDER_ROUTE) {
            val viewModel: FolderViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            FolderScreen(
                state = state,
                actions = DetailActions(
                    play = viewModel::play,
                    shuffle = viewModel::shuffle,
                    playSong = viewModel::playSong,
                    openFolder = { path ->
                        navController.navigate(Destination.Folder(path).route)
                    },
                    toggleFavourite = onToggleFavourite,
                ),
                onBack = { navController.popBackStack() },
                selection = selection,
                selectionActions = selectionActions,
                folderMarks = folderMarks,
            )
        }
        composable(PLAYLIST_ROUTE) {
            val viewModel: PlaylistViewModel = hiltViewModel()
            val detail by viewModel.state.collectAsStateWithLifecycle()

            PlaylistScreen(
                detail = detail,
                actions = PlaylistActions(
                    play = viewModel::play,
                    shuffle = viewModel::shuffle,
                    playSong = viewModel::playSong,
                    rename = viewModel::rename,
                    delete = viewModel::delete,
                    move = viewModel::move,
                    remove = viewModel::remove,
                    openMerge = onMergeTrack,
                    deleteTrack = onDeleteTrack,
                    toggleFavourite = onToggleFavourite,
                ),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destination.Search.route) {
            val viewModel: SearchViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            SearchScreen(
                state = state,
                actions = SearchActions(
                    onQueryChanged = viewModel::onQueryChanged,
                    onSearchSubmitted = viewModel::onSearchSubmitted,
                    clearRecent = viewModel::clearRecent,
                    openResult = { target ->
                        when (target) {
                            is SearchTarget.Song -> viewModel.playSong(target.index)
                            is SearchTarget.Album -> navController.navigate(
                                Destination.Album(target.key).route,
                            ) {
                                launchSingleTop = true
                            }
                            is SearchTarget.Artist -> navController.navigate(
                                Destination.Artist(target.name).route,
                            ) {
                                launchSingleTop = true
                            }
                            is SearchTarget.Genre -> navController.navigate(
                                Destination.Genre(target.name).route,
                            ) {
                                launchSingleTop = true
                            }
                            is SearchTarget.Playlist -> navController.navigate(
                                Destination.Playlist(target.id).route,
                            ) {
                                launchSingleTop = true
                            }
                        }
                    },
                    toggleFavourite = onToggleFavourite,
                ),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destination.Stats.route) {
            val viewModel: StatsViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val years by viewModel.years.collectAsStateWithLifecycle()

            StatsScreen(
                state = state,
                years = years,
                actions = StatsActions(
                    selectYear = viewModel::selectYear,
                    selectAllTime = viewModel::selectAllTime,
                    openRecap = { year ->
                        navController.navigate(Destination.YearReview(year).route) {
                            launchSingleTop = true
                        }
                    },
                ),
            )
        }
        composable(
            route = YEAR_REVIEW_ROUTE,
            arguments = listOf(
                navArgument(YEAR_REVIEW_YEAR_ARG) { type = NavType.IntType },
            ),
        ) {
            val viewModel: RecapViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val shareFile by viewModel.shareFile.collectAsStateWithLifecycle()

            YearReviewScreen(
                state = state,
                shareFile = shareFile,
                onShareHandled = viewModel::onShareHandled,
                actions = RecapActions(
                    close = { navController.popBackStack() },
                    share = viewModel::share,
                    playSong = viewModel::playSong,
                ),
            )
        }
        composable(Destination.Settings.route) {
            val viewModel: SettingsViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val exportedLogs by viewModel.exportedLogs.collectAsStateWithLifecycle()

            SettingsScreen(
                state = state,
                actions = SettingsActions(
                    setTheme = viewModel::setTheme,
                    setAccent = viewModel::setAccent,
                    setFont = viewModel::setFont,
                    setGlass = viewModel::setGlass,
                    setPauseOnHeadphoneDisconnect = viewModel::setPauseOnHeadphoneDisconnect,
                    setKeepScreenOnInNowPlaying = viewModel::setKeepScreenOnInNowPlaying,
                    exportDebugLogs = viewModel::exportDebugLogs,
                    rescanLibrary = viewModel::rescanLibrary,
                    openLibraryData = {
                        navController.navigate(Destination.LibraryData.route) {
                            launchSingleTop = true
                        }
                    },
                    openStatsData = {
                        navController.navigate(Destination.StatsData.route) {
                            launchSingleTop = true
                        }
                    },
                    openSync = {
                        val libraryEntry = runCatching {
                            navController.getBackStackEntry(Destination.Library.route)
                        }.getOrNull()
                        if (libraryEntry != null) {
                            libraryEntry.savedStateHandle[LIBRARY_TAB_KEY] = LibraryTab.Server
                            navController.popBackStack(
                                Destination.Library.route,
                                inclusive = false,
                            )
                        } else {
                            navController.navigate(Destination.Library.route) {
                                launchSingleTop = true
                            }
                        }
                    },
                    openConflicts = {
                        navController.navigate(Destination.Conflicts.route) {
                            launchSingleTop = true
                        }
                    },
                    openStorage = {
                        navController.navigate(Destination.Storage.route) {
                            launchSingleTop = true
                        }
                    },
                    openExclusions = {
                        navController.navigate(Destination.Exclusions.route) {
                            launchSingleTop = true
                        }
                    },
                    openNetwork = {
                        navController.navigate(Destination.NetworkSettings.route) {
                            launchSingleTop = true
                        }
                    },
                    openData = {
                        navController.navigate(Destination.Data.route) {
                            launchSingleTop = true
                        }
                    },
                    openAbout = {
                        navController.navigate(Destination.About.route) {
                            launchSingleTop = true
                        }
                    },
                ),
                exportedLogs = exportedLogs,
                onLogsShareHandled = viewModel::onLogsShareHandled,
            )
        }
        composable(Destination.About.route) {
            val viewModel: AboutViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            AboutScreen(
                state = state,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destination.Storage.route) {
            val viewModel: StorageViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            StorageScreen(
                state = state,
                actions = StorageActions(
                    restoreTrack = viewModel::restoreTrack,
                    restoreAll = viewModel::restoreAll,
                    openExclusions = {
                        navController.navigate(Destination.Exclusions.route) {
                            launchSingleTop = true
                        }
                    },
                ),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destination.Exclusions.route) {
            val viewModel: StorageViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            ExclusionsScreen(
                exclusions = state.exclusions,
                onRestore = viewModel::restoreTrack,
                onRestoreAll = viewModel::restoreAll,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destination.SyncSetup.route) {
            val viewModel: SyncViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            SyncSetupScreen(
                state = state,
                actions = syncSetupActions(
                    viewModel = viewModel,
                    onOpenNetwork = {
                        navController.navigate(Destination.NetworkSettings.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenConflicts = {
                        navController.navigate(Destination.Conflicts.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenConflict = { id ->
                        navController.navigate(Destination.ConflictDetail(id).route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenStorage = {
                        navController.navigate(Destination.Storage.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenExclusions = {
                        navController.navigate(Destination.Exclusions.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenAlbum = { key ->
                        navController.navigate(Destination.Album(key).route)
                    },
                    onBack = { navController.popBackStack() },
                ),
            )
        }
        composable(Destination.NetworkSettings.route) {
            val viewModel: NetworkSettingsViewModel = hiltViewModel()
            val policy by viewModel.policy.collectAsStateWithLifecycle()

            NetworkSettingsScreen(
                policy = policy,
                actions = NetworkSettingsActions(
                    back = { navController.popBackStack() },
                    setAllowMetered = viewModel::setAllowMetered,
                    setAllowRoaming = viewModel::setAllowRoaming,
                ),
            )
        }
        composable(Destination.Conflicts.route) {
            val viewModel: ConflictInboxViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            ConflictInboxScreen(
                state = state,
                actions = ConflictInboxActions(
                    back = { navController.popBackStack() },
                    open = { id ->
                        navController.navigate(Destination.ConflictDetail(id).route) {
                            launchSingleTop = true
                        }
                    },
                ),
            )
        }
        composable(
            route = CONFLICT_DETAIL_ROUTE,
            arguments = listOf(navArgument(CONFLICT_ID_ARG) { type = NavType.StringType }),
        ) {
            val viewModel: ConflictDetailViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            ConflictDetailScreen(
                state = state,
                actions = ConflictDetailActions(
                    back = { navController.popBackStack() },
                    chooseField = viewModel::chooseField,
                    chooseOrder = viewModel::chooseOrder,
                    keepMine = viewModel::keepMine,
                    keepServer = viewModel::keepServer,
                    applyChoices = viewModel::applyChoices,
                    restore = viewModel::restore,
                    deleteEverywhere = viewModel::deleteEverywhere,
                    dismissError = viewModel::dismissError,
                ),
            )
        }
        composable(Destination.LibraryData.route) {
            val viewModel: LibraryDataViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            LibraryDataScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onFolderPicked = viewModel::startExport,
            )
        }
        composable(Destination.StatsData.route) {
            val viewModel: StatsDataViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            StatsDataScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onFolderPicked = viewModel::startExport,
            )
        }
        composable(Destination.Data.route) {
            val viewModel: DataViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            DataScreen(
                state = state,
                actions = DataActions(
                    back = { navController.popBackStack() },
                    export = viewModel::startExport,
                    inspect = viewModel::inspect,
                    confirmRestore = viewModel::confirmRestore,
                    cancelRestore = viewModel::cancelRestore,
                ),
            )
        }
        composable(Destination.Onboarding.route) {
            val viewModel: OnboardingViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            OnboardingScreen(
                state = state,
                actions = OnboardingActions(
                    next = viewModel::next,
                    back = viewModel::back,
                    skip = viewModel::skip,
                    importFolder = viewModel::importFolder,
                    finish = viewModel::finish,
                    openSync = {
                        navController.navigate(Destination.SyncSetup.route) {
                            launchSingleTop = true
                        }
                    },
                ),
                onFinished = {
                    navController.navigate(Destination.Library.route) {
                        popUpTo(Destination.Onboarding.route) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(Destination.NowPlaying.route) {
            val viewModel: NowPlayingViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            NowPlayingScreen(
                state = state,
                actions = NowPlayingActions(
                    playPause = viewModel::togglePlayPause,
                    next = viewModel::next,
                    previous = viewModel::previous,
                    seek = viewModel::seek,
                    toggleShuffle = viewModel::toggleShuffle,
                    cycleRepeat = viewModel::cycleRepeat,
                    openTags = {
                        val trackId = state.track?.id
                        if (trackId != null) {
                            navController.navigate(Destination.TagEditor(trackId).route) {
                                launchSingleTop = true
                            }
                        }
                    },
                    toggleFavourite = { favourite ->
                        state.track?.let { track ->
                            viewModel.setFavourite(track.id, favourite)
                        }
                    },
                ),
            )
        }
        composable(TAG_EDITOR_ROUTE) {
            val viewModel: TagEditorViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            LaunchedEffect(state.saved) {
                if (state.saved) {
                    navController.popBackStack()
                }
            }

            TagEditorScreen(
                state = state,
                actions = TagEditorActions(
                    onFieldChanged = viewModel::onFieldChanged,
                    onArtworkPicked = viewModel::onArtworkPicked,
                    onRemoveArtwork = viewModel::onRemoveArtwork,
                    save = viewModel::save,
                    writeToFile = viewModel::writeToFile,
                ),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Destination.Queue.route) {
            val viewModel: QueueViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            QueueScreen(
                state = state,
                actions = QueueActions(
                    select = viewModel::select,
                    remove = viewModel::remove,
                    move = viewModel::move,
                    clear = viewModel::clear,
                    saveAsPlaylist = { name, description ->
                        scope.launch {
                            val playlistId = runCatching {
                                viewModel.saveAsPlaylist(name, description)
                            }.getOrNull() ?: return@launch
                            navController.navigate(Destination.Playlist(playlistId).route) {
                                launchSingleTop = true
                            }
                        }
                    },
                    toggleFavourite = onToggleFavourite,
                ),
            )
        }
    }
}
