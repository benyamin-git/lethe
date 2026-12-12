package dev.benyamin.lethe.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import dev.benyamin.lethe.navigation.Destination
import dev.benyamin.lethe.navigation.TAG_EDITOR_ROUTE
import dev.benyamin.lethe.navigation.topLevelDestinations
import dev.benyamin.lethe.ui.components.BottomNav
import dev.benyamin.lethe.ui.theme.LocalGlassEnabled
import dev.benyamin.lethe.ui.theme.LocalHazeState
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.QuietField
import dev.chrisbanes.haze.rememberHazeState

private val routesWithoutMiniPlayer = setOf(
    Destination.NowPlaying.route,
    Destination.Queue.route,
    TAG_EDITOR_ROUTE,
    Destination.Onboarding.route,
)

internal fun shouldShowMiniPlayer(
    route: String?,
    selectionActive: Boolean,
    hasTrack: Boolean,
): Boolean = route != null &&
    hasTrack &&
    !selectionActive &&
    route !in routesWithoutMiniPlayer

internal fun shouldShowBottomNav(
    route: String?,
    selectionActive: Boolean,
): Boolean = route != null &&
    !selectionActive &&
    topLevelDestinations.any { destination -> destination.route == route }

@Composable
fun LetheScaffold(
    navController: NavHostController,
    miniPlayer: @Composable () -> Unit = {},
    miniPlayerVisible: Boolean = false,
    selectionActive: Boolean = false,
    conflictCount: Int = 0,
    content: @Composable () -> Unit,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showNav = shouldShowBottomNav(currentRoute, selectionActive)
    val showCard = shouldShowMiniPlayer(currentRoute, selectionActive, miniPlayerVisible)
    val colors = LocalLetheColors.current

    val hazeState = rememberHazeState()
    val glassEnabled = LocalGlassEnabled.current

    Box(modifier = Modifier.fillMaxSize()) {
        if (glassEnabled) {
            QuietField(hazeState = hazeState)
        }
        CompositionLocalProvider(LocalHazeState provides hazeState) {
            Scaffold(
                containerColor = if (glassEnabled) Color.Transparent else colors.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showCard || showNav) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (showCard) {
                                Box(
                                    modifier = if (showNav) {
                                        Modifier
                                    } else {
                                        Modifier.navigationBarsPadding()
                                    },
                                ) {
                                    miniPlayer()
                                }
                            }
                            if (showNav) {
                                BottomNav(
                                    currentRoute = currentRoute,
                                    conflictCount = conflictCount,
                                ) { destination ->
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            }
                        }
                    }
                },
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .statusBarsPadding()
                        .then(
                            if (showCard || showNav) {
                                Modifier
                            } else {
                                Modifier.navigationBarsPadding()
                            },
                        ),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .testTag("lethe-content"),
                    ) {
                        content()
                    }
                }
            }
        }
    }
}
