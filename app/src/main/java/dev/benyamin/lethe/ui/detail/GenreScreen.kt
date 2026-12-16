package dev.benyamin.lethe.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.DetailHeader
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.SelectionBar
import dev.benyamin.lethe.ui.components.SelectionHeader
import dev.benyamin.lethe.ui.library.SelectionActions
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.screenBackground

@Composable
fun GenreScreen(
    state: GenreUiState,
    actions: DetailActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
) {
    val colors = LocalLetheColors.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .screenBackground()
            .testTag("genre-screen"),
    ) {
        if (selection.active) {
            SelectionHeader(
                count = selection.count,
                onClose = selectionActions.clear,
                onSelectAll = {
                    selectionActions.selectAll(state.tracks.map { track -> track.id })
                },
            )
        } else {
            DetailHeader(
                title = state.name,
                subtitle = stringResource(R.string.detail_genre),
                meta = pluralStringResource(
                    R.plurals.library_song_count,
                    state.tracks.size,
                    formatCount(state.tracks.size),
                ),
                onBack = onBack,
            )
        }
        if (!selection.active && state.tracks.isNotEmpty()) {
            PlayShuffleRow(onPlay = actions.play, onShuffle = actions.shuffle)
        }
        ListPanel(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = if (selection.active) 0.dp else 16.dp,
                ),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("genre-tracks"),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                item {
                    SectionHeader(
                        title = stringResource(R.string.detail_songs),
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                if (state.tracks.isEmpty()) {
                    item { DetailEmptyState() }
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
        }
        if (selection.active) {
            SelectionBar(
                onEditTags = selectionActions.editTags,
                onDelete = selectionActions.requestDelete,
                onWriteTags = selectionActions.writeTags,
                onAddToPlaylist = selectionActions.addToPlaylist,
            )
        }
    }
}
