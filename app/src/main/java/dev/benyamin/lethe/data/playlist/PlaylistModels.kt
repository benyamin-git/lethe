package dev.benyamin.lethe.data.playlist

import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.Track

data class PlaylistDetail(
    val summary: PlaylistSummary,
    val items: List<PlaylistItemUi>,
)

data class PlaylistItemUi(
    val itemId: String,
    val track: Track,
    val position: Double,
)

/**
 * Outcome of adding a selection to a playlist.
 *
 * When [duplicates] is non-empty and duplicates were not explicitly allowed,
 * [added] is zero: the caller should warn and retry with `allowDuplicates`.
 */
data class AddResult(
    val added: Int,
    val duplicates: List<String>,
)
