package dev.benyamin.lethe.data.playlist

import dev.benyamin.lethe.playback.QueueEntry

/**
 * Maps the play queue, in order, to the track IDs of a new playlist.
 *
 * Duplicates are preserved: a queue that plays a song twice produces a
 * playlist that also contains it twice.
 */
object QueuePlaylistMapper {

    fun trackIds(entries: List<QueueEntry>): List<String> =
        entries.map { entry -> entry.track.id }
}
