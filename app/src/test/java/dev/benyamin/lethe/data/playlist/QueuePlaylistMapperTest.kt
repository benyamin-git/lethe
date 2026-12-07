package dev.benyamin.lethe.data.playlist

import dev.benyamin.lethe.data.db.entity.QueueItemEntity
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.playback.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class QueuePlaylistMapperTest {

    @Test
    fun mappingKeepsPlayOrder() {
        val entries = listOf(
            entry(0, track("a", "First Light")),
            entry(1, track("b", "Second Wind")),
            entry(2, track("c", "Third Coast")),
        )

        assertEquals(
            listOf("a", "b", "c"),
            QueuePlaylistMapper.trackIds(entries),
        )
    }

    @Test
    fun mappingKeepsRepeatedTracks() {
        val entries = listOf(
            entry(0, track("a", "First Light")),
            entry(1, track("b", "Second Wind")),
            entry(2, track("a", "First Light")),
        )

        assertEquals(
            listOf("a", "b", "a"),
            QueuePlaylistMapper.trackIds(entries),
        )
    }

    @Test
    fun emptyQueueMapsToNothing() {
        assertEquals(emptyList<String>(), QueuePlaylistMapper.trackIds(emptyList()))
    }

    private fun entry(index: Int, track: Track) = QueueEntry(
        item = QueueItemEntity(
            id = "queue-$index",
            trackId = track.id,
            originalPosition = index,
            shufflePosition = index,
            addedAt = 1_000L,
        ),
        track = track,
    )

    private fun track(id: String, title: String) = Track(
        id = id,
        title = title,
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = AudioFormat.Flac,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/$id.flac",
        filePath = "/music/$id.flac",
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        addedAt = 1_000L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )
}
