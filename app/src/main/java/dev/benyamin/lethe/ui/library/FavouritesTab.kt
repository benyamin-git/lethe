package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.SelectionHeader
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/**
 * Title-sorted favourite tracks. Rows behave like Songs, including the standard
 * overflow actions and contextual selection; the Songs sort and filter do not
 * apply here.
 */
@Composable
fun FavouritesTab(
    state: LibraryUiState,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
) {
    val colors = LocalLetheColors.current
    val favourites = state.favourites
    val ids = favourites.map { track -> track.id }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = if (selection.active) 0.dp else LocalLibraryChromeInset.current),
    ) {
        if (selection.active) {
            SelectionHeader(
                count = selection.count,
                onClose = selectionActions.clear,
                onSelectAll = { selectionActions.selectAll(ids) },
            )
        }

        if (favourites.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.favourites_empty_title),
                body = stringResource(R.string.favourites_empty_body),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            if (!selection.active) {
                PlayShuffleRow(
                    onPlay = { actions.playFavourites(false) },
                    onShuffle = { actions.playFavourites(true) },
                )
            }
            ListPanel(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("library-favourites"),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    itemsIndexed(favourites, key = { _, track -> track.id }) { index, track ->
                        SongRow(
                            track = track,
                            selected = if (selection.active) {
                                track.id in selection.selectedIds
                            } else {
                                null
                            },
                            onClick = {
                                if (selection.active) {
                                    selectionActions.toggle(track.id)
                                } else {
                                    actions.playSong(ids, index)
                                }
                            },
                            onLongClick = { selectionActions.enterSelection(track.id) },
                            onMerge = if (selection.active) {
                                null
                            } else {
                                { actions.openMerge(track.id) }
                            },
                            onRemoveFromDevice = if (selection.active) {
                                null
                            } else {
                                { actions.removeFromDevice(track.id) }
                            },
                            onDownload = if (selection.active) {
                                null
                            } else {
                                { actions.downloadTrack(track.id) }
                            },
                            onToggleFavourite = {
                                actions.toggleFavourite(track.id, !track.favourite)
                            },
                        )
                        if (index < favourites.lastIndex) {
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
