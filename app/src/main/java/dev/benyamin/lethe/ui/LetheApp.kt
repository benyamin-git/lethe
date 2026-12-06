package dev.benyamin.lethe.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import dev.benyamin.lethe.navigation.Destination
import dev.benyamin.lethe.navigation.LetheNavHost
import dev.benyamin.lethe.ui.components.MiniPlayer
import dev.benyamin.lethe.ui.nowplaying.NowPlayingUiState
import dev.benyamin.lethe.ui.nowplaying.NowPlayingViewModel
import dev.benyamin.lethe.ui.theme.LetheTheme

@Composable
fun LetheApp() {
    val playbackViewModel: NowPlayingViewModel = hiltViewModel()
    val playbackState by playbackViewModel.state.collectAsStateWithLifecycle()

    LetheRoot(
        playbackState = playbackState,
        onPlayPause = playbackViewModel::togglePlayPause,
    )
}

@Composable
fun LetheRoot(
    playbackState: NowPlayingUiState = NowPlayingUiState(),
    onPlayPause: () -> Unit = {},
) {
    val navController = rememberNavController()

    LetheTheme {
        LetheScaffold(
            navController = navController,
            miniPlayer = {
                if (playbackState.track != null) {
                    MiniPlayer(
                        state = playbackState,
                        onOpen = {
                            navController.navigate(Destination.NowPlaying.route) {
                                launchSingleTop = true
                            }
                        },
                        onPlayPause = onPlayPause,
                        onOpenQueue = {
                            navController.navigate(Destination.Queue.route) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
            },
        ) {
            LetheNavHost(
                navController = navController,
                startDestination = Destination.Library.route,
            )
        }
    }
}
