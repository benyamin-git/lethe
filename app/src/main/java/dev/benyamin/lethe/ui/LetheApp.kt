package dev.benyamin.lethe.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.rememberNavController
import dev.benyamin.lethe.navigation.Destination
import dev.benyamin.lethe.navigation.LetheNavHost
import dev.benyamin.lethe.ui.theme.LetheTheme

@Composable
fun LetheApp() {
    val navController = rememberNavController()

    LetheTheme {
        LetheScaffold(navController = navController) {
            LetheNavHost(
                navController = navController,
                startDestination = Destination.Library.route,
            )
        }
    }
}
