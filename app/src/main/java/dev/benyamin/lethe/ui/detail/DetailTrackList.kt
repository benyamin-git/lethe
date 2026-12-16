package dev.benyamin.lethe.ui.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.components.panelRow
import dev.benyamin.lethe.ui.components.panelRowPosition
import dev.benyamin.lethe.ui.library.SelectionActions
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/**
 * Song rows for a detail list. Normally the whole visible list becomes the
 * queue, starting at the tapped row; while selecting, taps toggle the row.
 */
internal fun LazyListScope.detailTrackItems(
    tracks: List<Track>,
    onPlaySong: (ids: List<String>, startIndex: Int) -> Unit,
    selection: SelectionState,
    selectionActions: SelectionActions,
    onToggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
) {
    val ids = tracks.map { track -> track.id }
    itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
        val colors = LocalLetheColors.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .panelRow(panelRowPosition(index, tracks.size)),
        ) {
            SongRow(
                track = track,
                selected = if (selection.active) track.id in selection.selectedIds else null,
                onClick = {
                    if (selection.active) {
                        selectionActions.toggle(track.id)
                    } else {
                        onPlaySong(ids, index)
                    }
                },
                onLongClick = { selectionActions.enterSelection(track.id) },
                onToggleFavourite = {
                    onToggleFavourite(track.id, !track.favourite)
                },
            )
            if (index < tracks.lastIndex) {
                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
            }
        }
    }
}

@Composable
internal fun DetailEmptyState() {
    EmptyState(
        title = stringResource(R.string.detail_empty),
        body = stringResource(R.string.detail_empty_body),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
    )
}
