package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.SelectionHeaderContent
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.components.panelRow
import dev.benyamin.lethe.ui.components.panelRowPosition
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

    val content: @Composable (Dp) -> Unit = { topInset ->
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("library-favourites"),
            contentPadding = PaddingValues(
                top = topInset + 4.dp,
                bottom = if (selection.active) 0.dp else 16.dp,
            ),
        ) {
            if (!selection.active) {
                item(key = "play-shuffle") {
                    PlayShuffleRow(
                        onPlay = { actions.playFavourites(false) },
                        onShuffle = { actions.playFavourites(true) },
                    )
                }
            }
            if (favourites.isEmpty()) {
                item(key = "favourites-empty") {
                    EmptyState(
                        title = stringResource(R.string.favourites_empty_title),
                        body = stringResource(R.string.favourites_empty_body),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                    )
                }
            } else {
                itemsIndexed(favourites, key = { _, track -> track.id }) { index, track ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .panelRow(panelRowPosition(index, favourites.size)),
                    ) {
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

    if (selection.active) {
        ChromeScreen(
            chrome = {
                SelectionHeaderContent(
                    count = selection.count,
                    onClose = selectionActions.clear,
                    onSelectAll = { selectionActions.selectAll(ids) },
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { topInset -> content(topInset) }
    } else {
        content(LocalLibraryChromeInset.current)
    }
}
