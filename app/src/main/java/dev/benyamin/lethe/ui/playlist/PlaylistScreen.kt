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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.playlist.PlaylistDetail
import dev.benyamin.lethe.ui.components.CountChip
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.panelRow
import dev.benyamin.lethe.ui.components.panelRowPosition
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale
import kotlin.math.roundToInt
import dev.benyamin.lethe.ui.theme.letheSheetColor
import dev.benyamin.lethe.ui.theme.letheMenuColor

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
    var reordering by rememberSaveable { mutableStateOf(false) }
    var draggingItemId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var menuOpen by remember { mutableStateOf(false) }
    val rowHeightPx = with(LocalDensity.current) { 64.dp.toPx() }

    LaunchedEffect(detail?.items?.isEmpty()) {
        if (detail?.items?.isEmpty() == true) {
            reordering = false
        }
    }

    ChromeScreen(
        chrome = {
            if (detail == null) {
                DetailChromeBar(onBack = onBack)
            } else {
                DetailChromeBar(
                    onBack = onBack,
                    topLabel = stringResource(R.string.playlist_title),
                    actions = {
                        if (reordering) {
                            TextButton(
                                onClick = {
                                    draggingItemId = null
                                    dragOffset = 0f
                                    reordering = false
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("playlist-reorder-done"),
                            ) {
                                Text(
                                    text = stringResource(R.string.playlist_reorder_done),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.primary,
                                )
                            }
                        } else {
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
                                    containerColor = letheMenuColor(),
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                ) {
                                    if (detail.items.size > 1) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.playlist_reorder)) },
                                            onClick = {
                                                menuOpen = false
                                                reordering = true
                                            },
                                            modifier = Modifier.testTag("playlist-reorder"),
                                        )
                                    }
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
                        }
                    },
                )
            }
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("playlist-screen"),
    ) { topInset ->
        if (detail == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topInset + 8.dp),
            ) {
                DetailHeaderContent(
                    title = stringResource(R.string.playlist_title),
                    showArtwork = false,
                )
                EmptyState(
                    title = stringResource(R.string.playlist_not_found),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            val songCount = pluralStringResource(
                R.plurals.library_song_count,
                detail.summary.trackCount,
                formatCount(detail.summary.trackCount),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("playlist-tracks"),
                contentPadding = PaddingValues(
                    top = topInset + 8.dp,
                    bottom = 16.dp,
                ),
            ) {
                item(key = "header") {
                    DetailHeaderContent(
                        title = detail.summary.name,
                        subtitle = detail.summary.description,
                        meta = metaLine(
                            songCount,
                            detail.summary.totalDurationMs
                                .takeIf { duration -> duration > 0 }
                                ?.let { duration -> formatTotalDuration(duration) },
                        ),
                        footnote = if (reordering) {
                            stringResource(R.string.playlist_reorder_hint)
                        } else {
                            updatedLabel(detail.summary.updatedAt)
                        },
                        showArtwork = true,
                        artwork = {
                            PlaylistCover(
                                artworkHashes = detail.summary.coverHashes,
                                title = detail.summary.name,
                                modifier = Modifier.size(96.dp),
                                shape = RoundedCornerShape(12.dp),
                            )
                        },
                    )
                }
                if (!reordering && detail.items.isNotEmpty()) {
                    item(key = "actions") {
                        PlayShuffleRow(onPlay = actions.play, onShuffle = actions.shuffle)
                    }
                }
                item(key = "tracks-header") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        PlaylistTracksHeader(count = detail.summary.trackCount)
                    }
                }
                if (detail.items.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            title = stringResource(R.string.playlist_empty_tracks),
                            body = stringResource(R.string.playlist_empty_tracks_body),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                        )
                    }
                } else {
                    val ids = detail.items.map { item -> item.track.id }
                    itemsIndexed(
                        detail.items,
                        key = { _, item -> item.itemId },
                    ) { index, item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .panelRow(panelRowPosition(index, detail.items.size)),
                        ) {
                            if (reordering) {
                                PlaylistTrackEditRow(
                                    track = item.track,
                                    dragging = draggingItemId == item.itemId,
                                    onDragStart = {
                                        draggingItemId = item.itemId
                                        dragOffset = 0f
                                    },
                                    onDrag = { delta -> dragOffset += delta },
                                    onDragEnd = {
                                        val target = (
                                            index + (dragOffset / rowHeightPx).roundToInt()
                                            ).coerceIn(0, detail.items.lastIndex)
                                        draggingItemId = null
                                        dragOffset = 0f
                                        if (target != index) {
                                            actions.move(index, target)
                                        }
                                    },
                                    onRemove = { actions.remove(item.itemId) },
                                    onDragCancel = {
                                        draggingItemId = null
                                        dragOffset = 0f
                                    },
                                    onMoveUp = if (index > 0) {
                                        { actions.move(index, index - 1) }
                                    } else {
                                        null
                                    },
                                    onMoveDown = if (index < detail.items.lastIndex) {
                                        { actions.move(index, index + 1) }
                                    } else {
                                        null
                                    },
                                )
                            } else {
                                SongRow(
                                    track = item.track,
                                    onClick = { actions.playSong(ids, index) },
                                    onMerge = { actions.openMerge(item.track.id) },
                                    onDelete = { actions.deleteTrack(item.track.id) },
                                    onRemoveFromDevice = {
                                        actions.removeFromDevice(item.track.id)
                                    },
                                    onDownload = { actions.downloadTrack(item.track.id) },
                                    onToggleFavourite = {
                                        actions.toggleFavourite(
                                            item.track.id,
                                            !item.track.favourite,
                                        )
                                    },
                                )
                            }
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
            containerColor = letheSheetColor(),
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
