package dev.benyamin.lethe.navigation

import android.net.Uri

sealed interface Destination {
    val route: String

    data object Library : Destination {
        override val route = "library"
    }

    data object Search : Destination {
        override val route = "search"
    }

    data object Download : Destination {
        override val route = "download"
    }

    data object Stats : Destination {
        override val route = "stats"
    }

    data object Settings : Destination {
        override val route = "settings"
    }

    data object NowPlaying : Destination {
        override val route = "now-playing"
    }

    data object Queue : Destination {
        override val route = "queue"
    }

    data class TagEditor(val trackId: String) : Destination {
        override val route = "tag-editor/${Uri.encode(trackId)}"
    }

    data class Playlist(val id: String) : Destination {
        override val route = "playlist/${Uri.encode(id)}"
    }

    data class Album(val key: String) : Destination {
        override val route = "album/${Uri.encode(key)}"
    }

    data class Artist(val name: String) : Destination {
        override val route = "artist/${Uri.encode(name)}"
    }

    data class Genre(val name: String) : Destination {
        override val route = "genre/${Uri.encode(name)}"
    }

    data class Folder(val path: String) : Destination {
        override val route = "folder?path=${Uri.encode(path)}"
    }

    data class YearReview(val year: Int) : Destination {
        override val route = "year-review/$year"
    }

    data object SyncSetup : Destination {
        override val route = "sync-setup"
    }

    data object Conflicts : Destination {
        override val route = "conflicts"
    }

    data class ConflictDetail(val id: String) : Destination {
        override val route = "conflicts/${Uri.encode(id)}"
    }

    data object Onboarding : Destination {
        override val route = "onboarding"
    }

    data object LibraryData : Destination {
        override val route = "settings/library-data"
    }

    data object StatsData : Destination {
        override val route = "settings/stats-data"
    }

    data object Storage : Destination {
        override val route = "settings/storage"
    }

    data object Exclusions : Destination {
        override val route = "settings/exclusions"
    }

    data object NetworkSettings : Destination {
        override val route = "settings/network"
    }

    data object Data : Destination {
        override val route = "settings/data"
    }

    data object About : Destination {
        override val route = "settings/about"
    }
}

enum class LibraryTab { Home, Songs, Favourites, Albums, Artists, Genres, Playlists, Folders }

const val ALBUM_ROUTE = "album/{key}"
const val ARTIST_ROUTE = "artist/{name}"
const val GENRE_ROUTE = "genre/{name}"
const val FOLDER_ROUTE = "folder?path={path}"
const val TAG_EDITOR_ROUTE = "tag-editor/{trackId}"
const val PLAYLIST_ROUTE = "playlist/{id}"
const val YEAR_REVIEW_ROUTE = "year-review/{year}"
const val YEAR_REVIEW_YEAR_ARG = "year"
const val CONFLICT_DETAIL_ROUTE = "conflicts/{conflictId}"
const val CONFLICT_ID_ARG = "conflictId"

val topLevelDestinations = listOf(
    Destination.Library,
    Destination.Queue,
    Destination.NowPlaying,
    Destination.Stats,
    Destination.Settings,
)
