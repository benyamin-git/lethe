package dev.benyamin.lethe.ui.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.SelectionBar
import dev.benyamin.lethe.ui.components.SelectionHeaderContent
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.library.SelectionActions
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun AlbumScreen(
    state: AlbumUiState,
    actions: DetailActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
    onRemoveFromDevice: (() -> Unit)? = null,
) {
    val colors = LocalLetheColors.current
    val songCount = pluralStringResource(
        R.plurals.library_song_count,
        state.tracks.size,
        formatCount(state.tracks.size),
    )

    ChromeScreen(
        chrome = {
            if (selection.active) {
                SelectionHeaderContent(
                    count = selection.count,
                    onClose = selectionActions.clear,
                    onSelectAll = {
                        selectionActions.selectAll(state.tracks.map { track -> track.id })
                    },
                )
            } else {
                DetailChromeBar(onBack = onBack)
            }
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("album-screen"),
    ) { topInset ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("album-tracks"),
                contentPadding = PaddingValues(
                    top = topInset + 8.dp,
                    bottom = if (selection.active) 80.dp else 16.dp,
                ),
            ) {
                if (!selection.active) {
                    item(key = "header") {
                        DetailHeaderContent(
                            title = state.title,
                            subtitle = state.albumArtist,
                            meta = metaLine(
                                state.year?.toString(),
                                songCount,
                                state.totalDurationMs
                                    .takeIf { duration -> duration > 0 }
                                    ?.let { duration -> formatTotalDuration(duration) },
                            ),
                            artworkHash = state.artworkHash,
                            artworkShape = RoundedCornerShape(12.dp),
                            artworkArtist = state.albumArtist,
                            showArtwork = true,
                        )
                    }
                    if (state.tracks.isNotEmpty()) {
                        item(key = "actions") {
                            Column {
                                PlayShuffleRow(onPlay = actions.play, onShuffle = actions.shuffle)
                                val removable = state.tracks
                                    .filter { track -> track.availability != TrackAvailability.Excluded }
                                if (onRemoveFromDevice != null &&
                                    removable.isNotEmpty() &&
                                    removable.all { track -> track.canExclude }
                                ) {
                                    TextButton(
                                        onClick = onRemoveFromDevice,
                                        modifier = Modifier
                                            .padding(start = 8.dp)
                                            .testTag("album-remove-device"),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.album_remove_device),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.textSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "songs-header") {
                    SectionHeader(
                        title = stringResource(R.string.detail_songs),
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
                if (state.tracks.isEmpty()) {
                    item(key = "empty") { DetailEmptyState() }
                } else {
                    detailTrackItems(
                        tracks = state.tracks,
                        onPlaySong = actions.playSong,
                        selection = selection,
                        selectionActions = selectionActions,
                        onToggleFavourite = actions.toggleFavourite,
                    )
                }
            }
            if (selection.active) {
                SelectionBar(
                    onEditTags = selectionActions.editTags,
                    onDelete = selectionActions.requestDelete,
                    onWriteTags = selectionActions.writeTags,
                    onAddToPlaylist = selectionActions.addToPlaylist,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}
