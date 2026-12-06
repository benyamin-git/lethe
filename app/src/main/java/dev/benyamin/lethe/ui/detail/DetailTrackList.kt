package dev.benyamin.lethe.ui.detail

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/**
 * Song rows for a detail list. The whole visible list becomes the queue, starting
 * at the tapped row.
 */
internal fun LazyListScope.detailTrackItems(
    tracks: List<Track>,
    onPlaySong: (ids: List<String>, startIndex: Int) -> Unit,
) {
    val ids = tracks.map { track -> track.id }
    itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
        val colors = LocalLetheColors.current
        SongRow(track = track, onClick = { onPlaySong(ids, index) })
        if (index < tracks.lastIndex) {
            HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
        }
    }
}

@Composable
internal fun DetailEmptyState() {
    EmptyState(
        title = stringResource(R.string.detail_empty),
        body = stringResource(R.string.detail_empty_body),
    )
}
