package dev.benyamin.lethe.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadPathsTest {

    @Test
    fun playlistPathUsesOriginalIndexAndSanitizedTitle() {
        assertEquals(
            "Downloads/Road Trip/03 - Night Drive.mp3",
            DownloadPaths.relativePath(
                kind = PreviewKind.Playlist,
                playlistTitle = "Road Trip",
                channel = "Channel",
                playlistIndex = 3,
                title = "Night Drive",
                extension = "MP3",
            ),
        )
        assertEquals(
            "Downloads/Road Trip/02 - Bad _ Name.m4a",
            DownloadPaths.relativePath(
                kind = PreviewKind.Playlist,
                playlistTitle = "Road Trip",
                channel = "Channel",
                playlistIndex = 2,
                title = "Bad / Name",
                extension = ".M4A",
            ),
        )
        assertEquals(
            "Downloads/Road Trip/12 - Song.opus",
            DownloadPaths.relativePath(
                kind = PreviewKind.Playlist,
                playlistTitle = "Road Trip",
                channel = "Channel",
                playlistIndex = 12,
                title = "Song",
                extension = "opus",
            ),
        )
    }

    @Test
    fun playlistPathFallsBackToChannelAndFirstIndex() {
        assertEquals(
            "Downloads/Channel/01 - Song.opus",
            DownloadPaths.relativePath(
                kind = PreviewKind.Playlist,
                playlistTitle = null,
                channel = "Channel",
                playlistIndex = null,
                title = "Song",
                extension = "opus",
            ),
        )
        assertEquals(
            "Downloads/Fallback/01 - Song.mp3",
            DownloadPaths.relativePath(
                kind = PreviewKind.Playlist,
                playlistTitle = "  ",
                channel = "Fallback",
                playlistIndex = 0,
                title = "Song",
                extension = "mp3",
            ),
        )
    }

    @Test
    fun videoPathUsesChannelFolderAndSanitizedNames() {
        assertEquals(
            "Downloads/Channel/Title.mp3",
            DownloadPaths.relativePath(
                kind = PreviewKind.Video,
                playlistTitle = "Ignored",
                channel = "Channel",
                playlistIndex = 4,
                title = "Title",
                extension = "MP3",
            ),
        )
        assertEquals(
            "Downloads/YouTube/What_ Happened.opus",
            DownloadPaths.relativePath(
                kind = PreviewKind.Video,
                playlistTitle = null,
                channel = " ",
                playlistIndex = null,
                title = "What? Happened",
                extension = "opus",
            ),
        )
    }
}
