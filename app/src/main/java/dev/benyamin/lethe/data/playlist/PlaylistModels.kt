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
