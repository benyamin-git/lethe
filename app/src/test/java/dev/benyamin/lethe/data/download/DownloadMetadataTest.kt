package dev.benyamin.lethe.data.download

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadMetadataTest {

    @Test
    fun playlistMetadataUsesPlaylistAlbumAndOriginalTrackNumber() {
        val metadata = downloadTrackMetadata(
            kind = PreviewKind.Playlist,
            playlistTitle = "Road Trip",
            channel = "Channel",
            entryTitle = "Song",
            entryArtist = null,
            playlistIndex = 3,
            uploadYear = 2024,
            youtubeId = "dQw4w9WgXcQ",
        )

        assertEquals("dQw4w9WgXcQ", metadata.youtubeId)
        assertEquals("Song", metadata.title)
        assertEquals("Channel", metadata.artist)
        assertEquals("Road Trip", metadata.album)
        assertEquals("Channel", metadata.albumArtist)
        assertEquals(3, metadata.trackNo)
        assertEquals(2024, metadata.year)
    }

    @Test
    fun entryArtistOverridesChannelAndVideoUsesChannelAlbum() {
        val metadata = downloadTrackMetadata(
            kind = PreviewKind.Video,
            playlistTitle = "Ignored",
            channel = "Channel",
            entryTitle = "Song",
            entryArtist = "Featured Artist",
            playlistIndex = 3,
            uploadYear = null,
            youtubeId = "dQw4w9WgXcQ",
        )

        assertEquals("Featured Artist", metadata.artist)
        assertEquals("Channel", metadata.album)
        assertEquals("Channel", metadata.albumArtist)
        assertNull(metadata.trackNo)
        assertNull(metadata.year)
    }

    @Test
    fun nativeTagsCarryDirectMappingAndArtwork() {
        val artwork = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2)
        val tags = downloadTrackMetadata(
            kind = PreviewKind.Playlist,
            playlistTitle = "Road Trip",
            channel = "Channel",
            entryTitle = "Song",
            entryArtist = null,
            playlistIndex = 3,
            uploadYear = 2024,
            youtubeId = "dQw4w9WgXcQ",
        ).toNativeTags(artwork)

        assertEquals("Song", tags.title)
        assertEquals("Channel", tags.artist)
        assertEquals("Road Trip", tags.album)
        assertEquals("Channel", tags.albumArtist)
        assertEquals("2024", tags.year)
        assertEquals("3", tags.track)
        assertNull(tags.disc)
        assertNull(tags.genre)
        assertNull(tags.composer)
        assertNull(tags.comment)
        assertArrayEquals(artwork, tags.artwork)
        assertEquals(0L, tags.durationMs)
        assertEquals(0, tags.sampleRate)
    }
}
