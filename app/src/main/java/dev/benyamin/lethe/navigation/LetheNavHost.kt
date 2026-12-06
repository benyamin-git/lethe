package dev.benyamin.lethe.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.PlaceholderScreen
import dev.benyamin.lethe.ui.library.LibraryActions
import dev.benyamin.lethe.ui.library.LibraryScreen
import dev.benyamin.lethe.ui.library.LibraryViewModel
import dev.benyamin.lethe.ui.nowplaying.NowPlayingActions
import dev.benyamin.lethe.ui.nowplaying.NowPlayingScreen
import dev.benyamin.lethe.ui.nowplaying.NowPlayingViewModel
import dev.benyamin.lethe.ui.onboarding.OnboardingActions
import dev.benyamin.lethe.ui.onboarding.OnboardingScreen
import dev.benyamin.lethe.ui.onboarding.OnboardingViewModel
import dev.benyamin.lethe.ui.queue.QueueActions
import dev.benyamin.lethe.ui.queue.QueueScreen
import dev.benyamin.lethe.ui.queue.QueueViewModel
import dev.benyamin.lethe.ui.settings.SettingsActions
import dev.benyamin.lethe.ui.settings.SettingsScreen
import dev.benyamin.lethe.ui.settings.SettingsViewModel

@Composable
fun LetheNavHost(
    navController: NavHostController,
    startDestination: String,
) {
    NavHost(navController = navController, startDestination = startDestination) {
        composable(Destination.Library.route) {
            val viewModel: LibraryViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            LibraryScreen(
                state = state,
                songs = viewModel.songs,
                actions = LibraryActions(
                    selectTab = viewModel::selectTab,
                    playSong = viewModel::playSong,
                    openAlbum = {},
                    openArtist = {},
                    openGenre = {},
                    openPlaylist = {},
                    openFolder = {},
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
                    setSongSort = viewModel::setSongSort,
                    setSongFilter = viewModel::setSongFilter,
                ),
            )
        }
        composable(Destination.Search.route) {
            PlaceholderScreen(stringResource(R.string.nav_search))
        }
        composable(Destination.Stats.route) {
            PlaceholderScreen(stringResource(R.string.nav_stats))
        }
        composable(Destination.Settings.route) {
            val viewModel: SettingsViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val exportedLogs by viewModel.exportedLogs.collectAsStateWithLifecycle()

            SettingsScreen(
                state = state,
                actions = SettingsActions(
                    setTheme = viewModel::setTheme,
                    setPauseOnHeadphoneDisconnect = viewModel::setPauseOnHeadphoneDisconnect,
                    setKeepScreenOnInNowPlaying = viewModel::setKeepScreenOnInNowPlaying,
                    exportDebugLogs = viewModel::exportDebugLogs,
                ),
                exportedLogs = exportedLogs,
                onLogsShareHandled = viewModel::onLogsShareHandled,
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
                    openQueue = {
                        navController.navigate(Destination.Queue.route) {
                            launchSingleTop = true
                        }
                    },
                ),
                onClose = { navController.popBackStack() },
            )
        }
        composable(Destination.Queue.route) {
            val viewModel: QueueViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()

            QueueScreen(
                state = state,
                actions = QueueActions(
                    select = viewModel::select,
                    close = { navController.popBackStack() },
                ),
            )
        }
    }
}
