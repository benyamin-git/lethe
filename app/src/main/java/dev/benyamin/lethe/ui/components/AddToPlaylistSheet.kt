package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.ui.playlist.PlaylistCover
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.letheSheetColor

/** Picks an existing playlist or starts a new one for the current selection. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    playlists: List<PlaylistSummary>,
    trackCount: Int,
    onChoose: (String) -> Unit,
    onNewPlaylist: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    error: Boolean = false,
) {
    val colors = LocalLetheColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = letheSheetColor(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier.testTag("add-to-playlist-sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.playlist_add_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.library_song_count,
                        trackCount,
                        formatCount(trackCount),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
            }

            if (error) {
                Text(
                    text = stringResource(R.string.playlist_add_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.loss,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .testTag("add-to-playlist-error"),
                )
            }

            AddToPlaylistRow(
                title = stringResource(R.string.playlist_add_new),
                subtitle = null,
                leading = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .padding(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_plus),
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
                onClick = onNewPlaylist,
                modifier = Modifier.testTag("add-to-playlist-new"),
            )

            if (playlists.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                    playlists.forEach { playlist ->
                        AddToPlaylistRow(
                            title = playlist.name,
                            subtitle = pluralStringResource(
                                R.plurals.library_song_count,
                                playlist.trackCount,
                                formatCount(playlist.trackCount),
                            ),
                            leading = {
                                PlaylistCover(
                                    artworkHashes = playlist.coverHashes,
                                    title = playlist.name,
                                    modifier = Modifier.size(40.dp),
                                    shape = RoundedCornerShape(8.dp),
                                )
                            },
                            onClick = { onChoose(playlist.id) },
                            modifier = Modifier.testTag("add-to-playlist-${playlist.id}"),
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.playlist_add_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    text = stringResource(R.string.playlist_add_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun AddToPlaylistRow(
    title: String,
    subtitle: String?,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Confirms adding a second copy of tracks the playlist already contains. */
@Composable
fun DuplicateTracksDialog(
    duplicateCount: Int,
    onAddAnyway: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
            containerColor = letheSheetColor(),
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.playlist_duplicate_title)) },
        text = {
            Text(
                pluralStringResource(
                    R.plurals.playlist_duplicate_body,
                    duplicateCount,
                    formatCount(duplicateCount),
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onAddAnyway,
                modifier = Modifier.testTag("playlist-duplicate-add"),
            ) {
                Text(stringResource(R.string.playlist_duplicate_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.playlist_duplicate_cancel))
            }
        },
        modifier = Modifier.testTag("playlist-duplicate-dialog"),
    )
}
