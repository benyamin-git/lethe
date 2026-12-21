package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.panelRow
import dev.benyamin.lethe.ui.components.panelRowPosition
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.playlist.PlaylistCover
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun PlaylistsTab(
    playlists: List<PlaylistSummary>,
    onOpen: (String) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("library-playlists"),
        contentPadding = PaddingValues(
            top = LocalLibraryChromeInset.current + 4.dp,
            bottom = 16.dp,
        ),
    ) {
        item(key = "playlists-header") {
            SectionHeader(
                title = stringResource(R.string.library_section_playlists),
                actionLabel = stringResource(R.string.playlist_new),
                actionTag = "playlists-new",
                onAction = onCreate,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (playlists.isEmpty()) {
            item(key = "playlists-empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    EmptyState(
                        title = stringResource(R.string.library_empty_playlists),
                        body = stringResource(R.string.library_empty_playlists_body),
                    )
                    Button(
                        onClick = onCreate,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("playlists-new-empty"),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text(stringResource(R.string.playlist_new))
                    }
                }
            }
        } else {
            itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { index, playlist ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = if (index == 0) 8.dp else 0.dp)
                        .panelRow(panelRowPosition(index, playlists.size)),
                ) {
                    PlaylistRow(playlist = playlist, onClick = { onOpen(playlist.id) })
                    if (index < playlists.lastIndex) {
                        HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistRow(
    playlist: PlaylistSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("playlist-row-${playlist.id}")
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistCover(
            artworkHashes = playlist.coverHashes,
            title = playlist.name,
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    R.string.library_playlist_meta,
                    pluralStringResource(
                        R.plurals.library_song_count,
                        playlist.trackCount,
                        formatCount(playlist.trackCount),
                    ),
                    formatTotalDuration(playlist.totalDurationMs),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}
