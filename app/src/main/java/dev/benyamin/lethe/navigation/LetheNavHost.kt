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
import dev.benyamin.lethe.ui.nowplaying.NowPlayingActions
import dev.benyamin.lethe.ui.nowplaying.NowPlayingScreen
import dev.benyamin.lethe.ui.nowplaying.NowPlayingViewModel
import dev.benyamin.lethe.ui.queue.QueueActions
import dev.benyamin.lethe.ui.queue.QueueScreen
import dev.benyamin.lethe.ui.queue.QueueViewModel

@Composable
fun LetheNavHost(
    navController: NavHostController,
    startDestination: String,
) {
    NavHost(navController = navController, startDestination = startDestination) {
        composable(Destination.Library.route) {
            PlaceholderScreen(stringResource(R.string.nav_library))
        }
        composable(Destination.Search.route) {
            PlaceholderScreen(stringResource(R.string.nav_search))
        }
        composable(Destination.Stats.route) {
            PlaceholderScreen(stringResource(R.string.nav_stats))
        }
        composable(Destination.Settings.route) {
            PlaceholderScreen(stringResource(R.string.nav_settings))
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
