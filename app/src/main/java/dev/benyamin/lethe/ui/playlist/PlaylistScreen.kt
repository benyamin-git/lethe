package dev.benyamin.lethe.ui.playlist

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.playlist.PlaylistDetail
import dev.benyamin.lethe.ui.components.CountChip
import dev.benyamin.lethe.ui.components.DetailHeader
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale

@Composable
fun PlaylistScreen(
    detail: PlaylistDetail?,
    actions: PlaylistActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("playlist-screen"),
    ) {
        if (detail == null) {
            DetailHeader(
                title = stringResource(R.string.playlist_title),
                onBack = onBack,
            )
            EmptyState(
                title = stringResource(R.string.playlist_not_found),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val songCount = pluralStringResource(
                R.plurals.library_song_count,
                detail.summary.trackCount,
                formatCount(detail.summary.trackCount),
            )
            var menuOpen by remember { mutableStateOf(false) }

            DetailHeader(
                title = detail.summary.name,
                subtitle = detail.summary.description,
                topLabel = stringResource(R.string.playlist_title),
                meta = metaLine(
                    songCount,
                    detail.summary.totalDurationMs
                        .takeIf { duration -> duration > 0 }
                        ?.let { duration -> formatTotalDuration(duration) },
                ),
                footnote = updatedLabel(detail.summary.updatedAt),
                showArtwork = true,
                artwork = {
                    PlaylistCover(
                        artworkHashes = detail.summary.coverHashes,
                        title = detail.summary.name,
                        modifier = Modifier.size(96.dp),
                        shape = RoundedCornerShape(12.dp),
                    )
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("playlist-more"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_more),
                                contentDescription = stringResource(R.string.playlist_more),
                                tint = colors.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.playlist_rename)) },
                                onClick = {
                                    menuOpen = false
                                    editing = true
                                },
                                modifier = Modifier.testTag("playlist-rename"),
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.playlist_delete),
                                        color = colors.loss,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    confirmingDelete = true
                                },
                                modifier = Modifier.testTag("playlist-delete"),
                            )
                        }
                    }
                },
                onBack = onBack,
            )

            if (detail.items.isNotEmpty()) {
                PlayShuffleRow(onPlay = actions.play, onShuffle = actions.shuffle)
            }

            ListPanel(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("playlist-tracks"),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    item {
                        PlaylistTracksHeader(count = detail.summary.trackCount)
                    }
                    if (detail.items.isEmpty()) {
                        item {
                            EmptyState(
                                title = stringResource(R.string.playlist_empty_tracks),
                                body = stringResource(R.string.playlist_empty_tracks_body),
                            )
                        }
                    } else {
                        val ids = detail.items.map { item -> item.track.id }
                        itemsIndexed(
                            detail.items,
                            key = { _, item -> item.itemId },
                        ) { index, item ->
                            SongRow(
                                track = item.track,
                                onClick = { actions.playSong(ids, index) },
                            )
                            if (index < detail.items.lastIndex) {
                                HorizontalDivider(
                                    color = colors.outlineSoft,
                                    thickness = 1.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (editing && detail != null) {
        PlaylistEditSheet(
            title = stringResource(R.string.playlist_edit_rename_title),
            initialName = detail.summary.name,
            initialDescription = detail.summary.description.orEmpty(),
            onSave = { name, description ->
                editing = false
                actions.rename(name, description)
            },
            onDismiss = { editing = false },
        )
    }

    if (confirmingDelete && detail != null) {
        DeletePlaylistDialog(
            name = detail.summary.name,
            trackCount = detail.summary.trackCount,
            onConfirm = {
                confirmingDelete = false
                actions.delete()
                onBack()
            },
            onDismiss = { confirmingDelete = false },
        )
    }
}

@Composable
private fun PlaylistTracksHeader(count: Int) {
    val colors = LocalLetheColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.playlist_tracks).uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        CountChip(text = formatCount(count))
    }
}

@Composable
private fun DeletePlaylistDialog(
    name: String,
    trackCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLetheColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_delete_title)) },
        text = {
            if (trackCount > 0) {
                val countLabel = pluralStringResource(
                    R.plurals.library_song_count,
                    trackCount,
                    formatCount(trackCount),
                )
                Text(
                    pluralStringResource(
                        R.plurals.playlist_delete_body,
                        trackCount,
                        name,
                        countLabel,
                    ),
                )
            } else {
                Text(stringResource(R.string.playlist_delete_body_empty, name))
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("playlist-delete-confirm"),
            ) {
                Text(
                    text = stringResource(R.string.playlist_delete_confirm),
                    color = colors.loss,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.playlist_delete_cancel))
            }
        },
        modifier = Modifier.testTag("playlist-delete-dialog"),
    )
}

@Composable
private fun updatedLabel(updatedAt: Long): String {
    val now = remember(updatedAt) { System.currentTimeMillis() }
    if (now - updatedAt < DateUtils.MINUTE_IN_MILLIS) {
        return stringResource(R.string.playlist_updated_now)
    }
    val relative = DateUtils.getRelativeTimeSpanString(
        updatedAt,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    )
    return stringResource(R.string.playlist_updated, relative)
}
