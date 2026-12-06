package dev.benyamin.lethe.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.PlaceholderScreen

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
    }
}
