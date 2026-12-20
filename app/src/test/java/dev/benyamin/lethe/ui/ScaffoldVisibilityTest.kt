package dev.benyamin.lethe.ui

import dev.benyamin.lethe.navigation.ALBUM_ROUTE
import dev.benyamin.lethe.navigation.ARTIST_ROUTE
import dev.benyamin.lethe.navigation.CONFLICT_DETAIL_ROUTE
import dev.benyamin.lethe.navigation.Destination
import dev.benyamin.lethe.navigation.FOLDER_ROUTE
import dev.benyamin.lethe.navigation.GENRE_ROUTE
import dev.benyamin.lethe.navigation.PLAYLIST_ROUTE
import dev.benyamin.lethe.navigation.TAG_EDITOR_ROUTE
import dev.benyamin.lethe.navigation.topLevelDestinations
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaffoldVisibilityTest {

    // The parameterised Destination data classes percent-encode with
    // android.net.Uri, which is not available on the local JVM; the route
    // patterns below are the same strings the NavHost registers.
    private val parameterisedDetailRoutes = listOf(
        ALBUM_ROUTE,
        ARTIST_ROUTE,
        GENRE_ROUTE,
        FOLDER_ROUTE,
        PLAYLIST_ROUTE,
        CONFLICT_DETAIL_ROUTE,
    )

    private val staticDetailRoutes = listOf(
        Destination.YearReview(2026).route,
        Destination.SyncSetup.route,
        Destination.Conflicts.route,
        Destination.LibraryData.route,
        Destination.StatsData.route,
        Destination.Storage.route,
        Destination.Exclusions.route,
        Destination.NetworkSettings.route,
        Destination.Data.route,
        Destination.About.route,
        Destination.Download.route,
    )

    private val detailRoutes = parameterisedDetailRoutes + staticDetailRoutes

    @Test
    fun miniPlayerShowsOnEveryDetailRoute() {
        detailRoutes.forEach { route ->
            assertTrue(route, shouldShowMiniPlayer(route, selectionActive = false, hasTrack = true))
        }
    }

    @Test
    fun miniPlayerShowsOnQueueAndHidesOnNowPlayingTagEditorAndOnboarding() {
        assertTrue(
            shouldShowMiniPlayer(Destination.Queue.route, selectionActive = false, hasTrack = true),
        )
        listOf(
            Destination.NowPlaying.route,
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
