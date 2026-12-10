package dev.benyamin.lethe.ui

import dev.benyamin.lethe.navigation.Destination
import dev.benyamin.lethe.navigation.TAG_EDITOR_ROUTE
import dev.benyamin.lethe.navigation.topLevelDestinations
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaffoldVisibilityTest {

    private val detailRoutes = listOf(
        Destination.Album("key").route,
        Destination.Artist("name").route,
        Destination.Genre("name").route,
        Destination.Folder("/music").route,
        Destination.Playlist("id").route,
        Destination.YearReview(2026).route,
        Destination.SyncSetup.route,
        Destination.Conflicts.route,
        Destination.ConflictDetail("id").route,
        Destination.LibraryData.route,
        Destination.StatsData.route,
        Destination.Storage.route,
        Destination.Exclusions.route,
        Destination.NetworkSettings.route,
        Destination.Data.route,
        Destination.About.route,
    )

    @Test
    fun miniPlayerShowsOnEveryDetailRoute() {
        detailRoutes.forEach { route ->
            assertTrue(route, shouldShowMiniPlayer(route, selectionActive = false, hasTrack = true))
        }
    }

    @Test
    fun miniPlayerHidesOnNowPlayingQueueTagEditorAndOnboarding() {
        listOf(
            Destination.NowPlaying.route,
            Destination.Queue.route,
            TAG_EDITOR_ROUTE,
            Destination.Onboarding.route,
        ).forEach { route ->
            assertFalse(route, shouldShowMiniPlayer(route, selectionActive = false, hasTrack = true))
        }
    }

    @Test
    fun miniPlayerRequiresATrackAndNoSelection() {
        assertFalse(shouldShowMiniPlayer(Destination.Library.route, false, hasTrack = false))
        assertFalse(shouldShowMiniPlayer(Destination.Library.route, selectionActive = true, hasTrack = true))
        assertFalse(shouldShowMiniPlayer(route = null, selectionActive = false, hasTrack = true))
    }

    @Test
    fun bottomNavShowsOnlyOnTopLevelRoutes() {
        topLevelDestinations.forEach { destination ->
            assertTrue(
                destination.route,
                shouldShowBottomNav(destination.route, selectionActive = false),
            )
        }

        detailRoutes
            .plus(Destination.Search.route)
            .plus(Destination.NowPlaying.route)
            .plus(TAG_EDITOR_ROUTE)
            .plus(Destination.Onboarding.route)
            .forEach { route ->
                assertFalse(route, shouldShowBottomNav(route, selectionActive = false))
            }

        assertFalse(
            shouldShowBottomNav(Destination.Library.route, selectionActive = true),
        )
        assertFalse(shouldShowBottomNav(route = null, selectionActive = false))
    }
}
