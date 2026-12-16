package dev.benyamin.lethe.ui.library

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.ArtistSummary
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun ArtistsTab(
    artists: List<ArtistSummary>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.library_empty_artists),
            modifier = modifier
                .fillMaxSize()
                .padding(top = LocalLibraryChromeInset.current),
        )
        return
    }

    val colors = LocalLetheColors.current

    ListPanel(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("library-artists"),
            contentPadding = PaddingValues(
                top = LocalLibraryChromeInset.current + 4.dp,
                bottom = 4.dp,
            ),
        ) {
            itemsIndexed(artists, key = { _, artist -> artist.name }) { index, artist ->
                ArtistRow(artist = artist, onClick = { onOpen(artist.name) })
                if (index < artists.lastIndex) {
                    HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                }
            }
        }
    }
}

@Composable
private fun ArtistRow(
    artist: ArtistSummary,
    onClick: () -> Unit,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("artist-row-${artist.name}")
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            artworkHash = artist.artworkHash,
            title = artist.name,
            artist = stringResource(R.string.library_tab_artists),
            modifier = Modifier.size(48.dp),
            shape = CircleShape,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    R.string.library_artist_meta,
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
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}
