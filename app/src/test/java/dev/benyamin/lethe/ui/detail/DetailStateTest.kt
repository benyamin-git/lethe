package dev.benyamin.lethe.ui.detail

import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.albumKey
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.data.trackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailStateTest {

    @Test
    fun albumKeyPrefersAlbumArtistAndFallsBackToTrackArtist() {
        assertEquals(
            "Album Artist|Glass Harbor",
            albumKey("Album Artist", "Track Artist", "Glass Harbor"),
        )
        assertEquals("Track Artist|Glass Harbor", albumKey("", "Track Artist", "Glass Harbor"))
    }

    @Test
    fun albumStateMapsMetadataAndKeepsDiscOrder() {
        val tracks: List<Track> = listOf(
            trackEntity(
                id = "disc2",
                title = "Finale",
                album = "Glass Harbor",
                albumArtist = "Album Artist",
            ).copy(
                artist = "Track Artist",
                discNo = 2,
                trackNo = 1,
                year = 2026,
                artworkHash = "cover",
                durationMs = 200_000L,
            ),
            trackEntity(
                id = "disc1",
                title = "Overture",
                album = "Glass Harbor",
                albumArtist = "Album Artist",
            ).copy(
                artist = "Track Artist",
                discNo = 1,
                trackNo = 1,
                year = 2026,
                durationMs = 100_000L,
            ),
        ).map { entity -> entity.toTrack() }

        val state = albumStateFrom("Album Artist|Glass Harbor", tracks)

        assertEquals("Glass Harbor", state.title)
        assertEquals("Album Artist", state.albumArtist)
        assertEquals(2026, state.year)
        assertEquals("cover", state.artworkHash)
        assertEquals(listOf("disc2", "disc1"), state.tracks.map { it.id })
        assertEquals(300_000L, state.totalDurationMs)
    }

    @Test
    fun emptyAlbumStateFallsBackToTheKey() {
        val state = albumStateFrom("Album Artist|Glass Harbor", emptyList())

        assertEquals("Glass Harbor", state.title)
        assertEquals("Album Artist|Glass Harbor", state.key)
        assertEquals(0L, state.totalDurationMs)
        assertNull(state.artworkHash)
    }
}
