package dev.benyamin.lethe.ui.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.SelectionBar
import dev.benyamin.lethe.ui.components.SelectionHeaderContent
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.library.SelectionActions
import dev.benyamin.lethe.ui.library.SelectionState

@Composable
fun GenreScreen(
    state: GenreUiState,
    actions: DetailActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
) {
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
            .testTag("genre-screen"),
    ) { topInset ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("genre-tracks"),
                contentPadding = PaddingValues(
                    top = topInset + 8.dp,
                    bottom = if (selection.active) 80.dp else 16.dp,
                ),
            ) {
                if (!selection.active) {
                    item(key = "header") {
                        DetailHeaderContent(
                            title = state.name,
                            subtitle = stringResource(R.string.detail_genre),
                            meta = pluralStringResource(
                                R.plurals.library_song_count,
                                state.tracks.size,
                                formatCount(state.tracks.size),
                            ),
                        )
                    }
                    if (state.tracks.isNotEmpty()) {
                        item(key = "actions") {
                            PlayShuffleRow(onPlay = actions.play, onShuffle = actions.shuffle)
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
