package dev.benyamin.lethe.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.search.SearchResults
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.library.PlaylistRow
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/** Grouped search results in the same panel language as the library tabs. */
@Composable
fun SearchResultGroups(
    results: SearchResults,
    onOpen: (SearchTarget) -> Unit,
    modifier: Modifier = Modifier,
    onToggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
) {
    val colors = LocalLetheColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("search-results"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (results.songs.isNotEmpty()) {
            item(key = "songs-header") {
                SectionHeader(title = stringResource(R.string.detail_songs))
            }
            item(key = "songs") {
                ListPanel {
                    Column {
                        results.songs.forEachIndexed { index, song ->
                            SongRow(
                                track = song,
                                onClick = { onOpen(SearchTarget.Song(index)) },
                                onToggleFavourite = {
                                    onToggleFavourite(song.id, !song.favourite)
                                },
                            )
                            if (index < results.songs.lastIndex) {
                                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }

        if (results.albums.isNotEmpty()) {
            item(key = "albums-header") {
                SectionHeader(title = stringResource(R.string.detail_albums))
            }
            item(key = "albums") {
                ListPanel {
                    Column {
                        results.albums.forEachIndexed { index, album ->
                            SearchResultRow(
                                artworkHash = album.artworkHash,
                                title = album.title,
                                meta = metaLine(
                                    album.albumArtist,
                                    pluralStringResource(
                                        R.plurals.library_song_count,
                                        album.trackCount,
                                        formatCount(album.trackCount),
                                    ),
                                    formatTotalDuration(album.totalDurationMs),
                                ),
                                tag = "search-album-${album.key}",
                                onClick = { onOpen(SearchTarget.Album(album.key)) },
                                shape = RoundedCornerShape(8.dp),
                            )
                            if (index < results.albums.lastIndex) {
                                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }

        if (results.artists.isNotEmpty()) {
            item(key = "artists-header") {
                SectionHeader(title = stringResource(R.string.library_tab_artists))
            }
            item(key = "artists") {
                ListPanel {
                    Column {
                        results.artists.forEachIndexed { index, artist ->
                            SearchResultRow(
                                artworkHash = artist.artworkHash,
                                title = artist.name,
                                meta = metaLine(
                                    pluralStringResource(
                                        R.plurals.library_album_count,
                                        artist.albumCount,
                                        formatCount(artist.albumCount),
                                    ),
                                    pluralStringResource(
                                        R.plurals.library_song_count,
                                        artist.trackCount,
                                        formatCount(artist.trackCount),
                                    ),
                                ),
                                tag = "search-artist-${artist.name}",
                                onClick = { onOpen(SearchTarget.Artist(artist.name)) },
                                shape = CircleShape,
                            )
                            if (index < results.artists.lastIndex) {
                                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }

        if (results.genres.isNotEmpty()) {
            item(key = "genres-header") {
                SectionHeader(title = stringResource(R.string.library_tab_genres))
            }
            item(key = "genres") {
                ListPanel {
                    Column {
                        results.genres.forEachIndexed { index, genre ->
                            SearchResultRow(
                                artworkHash = null,
                                artworkArtist = stringResource(R.string.detail_genre),
                                title = genre.name,
                                meta = pluralStringResource(
                                    R.plurals.library_song_count,
                                    genre.trackCount,
                                    formatCount(genre.trackCount),
                                ),
                                tag = "search-genre-${genre.name}",
                                onClick = { onOpen(SearchTarget.Genre(genre.name)) },
                            )
                            if (index < results.genres.lastIndex) {
                                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }

        if (results.playlists.isNotEmpty()) {
            item(key = "playlists-header") {
                SectionHeader(title = stringResource(R.string.library_tab_playlists))
            }
            item(key = "playlists") {
                ListPanel {
                    Column {
                        results.playlists.forEachIndexed { index, playlist ->
                            PlaylistRow(
                                playlist = playlist,
                                onClick = { onOpen(SearchTarget.Playlist(playlist.id)) },
                            )
                            if (index < results.playlists.lastIndex) {
                                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    artworkHash: String?,
    title: String,
    meta: String,
    tag: String,
    onClick: () -> Unit,
    shape: Shape = RoundedCornerShape(8.dp),
    artworkArtist: String = "",
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            artworkHash = artworkHash,
            title = title,
            artist = artworkArtist,
            modifier = Modifier.size(44.dp),
            shape = shape,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
