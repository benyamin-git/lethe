package dev.benyamin.lethe.data.search

import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.ArtistSummary
import dev.benyamin.lethe.data.library.GenreSummary
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.Track

data class SearchResults(
    val songs: List<Track> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val artists: List<ArtistSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val genres: List<GenreSummary> = emptyList(),
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() &&
            albums.isEmpty() &&
            artists.isEmpty() &&
            playlists.isEmpty() &&
            genres.isEmpty()

    companion object {
        val EMPTY = SearchResults()
    }
}
