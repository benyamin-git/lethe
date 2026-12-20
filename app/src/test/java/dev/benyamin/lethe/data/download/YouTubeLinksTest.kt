package dev.benyamin.lethe.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinksTest {

    private val videoId = "dQw4w9WgXcQ"
    private val playlistId = "PL1234567890abcdef"

    @Test
    fun acceptsVideoLinksAndCanonicalizesThem() {
        val expected = ValidYouTubeLink.Video(
            videoId,
            "https://www.youtube.com/watch?v=$videoId",
        )
        listOf(
            "https://www.youtube.com/watch?v=$videoId",
            "https://youtube.com/watch?v=$videoId&list=$playlistId&index=4",
            "https://m.youtube.com/watch?v=$videoId",
            "https://music.youtube.com/watch?v=$videoId",
            "https://youtu.be/$videoId",
            "https://youtu.be/$videoId?t=42",
            "https://www.youtube.com/shorts/$videoId",
            "https://www.youtube.com/live/$videoId",
            "https://music.youtube.com/shorts/$videoId/",
        ).forEach { input ->
            assertEquals(input, expected, YouTubeLinks.parse(input))
        }
    }

    @Test
    fun acceptsPlaylistLinksAndCanonicalizesThem() {
        val expected = ValidYouTubeLink.Playlist(
            playlistId,
            "https://www.youtube.com/playlist?list=$playlistId",
        )
        listOf(
            "https://www.youtube.com/playlist?list=$playlistId",
            "https://music.youtube.com/playlist?list=$playlistId&si=abc",
            "https://m.youtube.com/playlist?list=$playlistId",
        ).forEach { input ->
            assertEquals(input, expected, YouTubeLinks.parse(input))
        }
    }

    @Test
    fun rejectsNonYouTubeMalformedAndInvalidLinks() {
        listOf(
            "",
            "   ",
            "http://www.youtube.com/watch?v=$videoId",
            "https://example.com/watch?v=$videoId",
            "https://youtube.com.evil.example/watch?v=$videoId",
            "https://user:pass@youtube.com/watch?v=$videoId",
            "https://youtube.com:8443/watch?v=$videoId",
            "https://www.youtube.com/watch",
            "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com/watch?v=$videoId!",
            "https://www.youtube.com/watch?v=${videoId}x",
            "https://www.youtube.com/channel/UC123",
            "https://www.youtube.com/embed/$videoId",
            "https://www.youtube.com/shorts/",
            "https://youtu.be/playlist?list=$playlistId",
            "https://www.youtube.com/playlist?list=",
            "https://www.youtube.com/playlist?list=bad/id",
            "javascript:alert(1)",
        ).forEach { input ->
            assertNull("expected rejection for $input", YouTubeLinks.parse(input))
        }
    }
}
