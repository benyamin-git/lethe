package dev.benyamin.lethe.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class DestinationsTest {

    @Test
    fun bottomBarHasFiveDestinationsWithNowPlayingInTheCenter() {
        assertEquals(
            listOf("library", "queue", "now-playing", "stats", "settings"),
            topLevelDestinations.map { destination -> destination.route },
        )
    }

    @Test
    fun downloadPageHasItsOwnRouteOutsideTheBottomBar() {
        assertEquals("download", Destination.Download.route)
    }
}
