package dev.benyamin.lethe.ui.detail

import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.playback.PlaybackController

/** Actions shared by the album, artist, genre and folder detail screens. */
data class DetailActions(
    val play: () -> Unit,
    val shuffle: () -> Unit,
    val playSong: (ids: List<String>, startIndex: Int) -> Unit,
    val openAlbum: (String) -> Unit = {},
    val openFolder: (String) -> Unit = {},
    val toggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
)

/** Queues the whole detail list from its first track, then applies the mode. */
internal fun startDetailPlayback(
    controller: PlaybackController,
    tracks: List<Track>,
    shuffle: Boolean,
) {
    val ids = tracks.map { track -> track.id }
    if (ids.isEmpty()) {
        return
    }
    controller.playTracks(ids, 0, shuffle)
}
