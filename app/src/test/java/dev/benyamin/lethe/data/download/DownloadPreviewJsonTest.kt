package dev.benyamin.lethe.data.download

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPreviewJsonTest {

    @Test
    fun parsesVideoPreview() {
        val result = parsePreviewJson(
            """
            {
              "ok": true,
              "kind": "video",
              "id": "dQw4w9WgXcQ",
              "title": "Video Title",
              "channel": "Channel",
              "duration_ms": 180000,
              "thumbnail_url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
              "entries": [
                {
                  "youtube_id": "dQw4w9WgXcQ",
                  "title": "Video Title",
                  "artist": "Channel",
                  "duration_ms": 180000,
                  "playlist_index": null
                }
              ],
              "skipped_unavailable": 0
            }
            """.trimIndent(),
        )
        assertTrue(result is PreviewResult.Success)
        val preview = (result as PreviewResult.Success).preview
        assertEquals(PreviewKind.Video, preview.kind)
        assertEquals("dQw4w9WgXcQ", preview.id)
        assertEquals("Video Title", preview.title)
        assertEquals("Channel", preview.channel)
        assertEquals(180_000L, preview.durationMs)
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
            preview.thumbnailUrl,
        )
        assertEquals(1, preview.entries.size)
        val entry = preview.entries.single()
        assertEquals("dQw4w9WgXcQ", entry.youtubeId)
        assertEquals("Video Title", entry.title)
        assertEquals("Channel", entry.artist)
        assertEquals(180_000L, entry.durationMs)
        assertNull(entry.playlistIndex)
        assertTrue(!entry.inLibrary)
        assertEquals(0, preview.skippedUnavailable)
    }

    @Test
    fun parsesPlaylistPreviewWithSkippedCountAndPositions() {
        val result = parsePreviewJson(
            """
            {
              "ok": true,
              "kind": "playlist",
              "id": "PL123",
              "title": "Mix",
              "channel": "Owner",
              "duration_ms": 300000,
              "thumbnail_url": null,
              "entries": [
                {
                  "youtube_id": "aaaaaaaaaaa",
                  "title": "First",
                  "artist": "Owner",
                  "duration_ms": 100000,
                  "playlist_index": 2
                },
                {
                  "youtube_id": "bbbbbbbbbbb",
                  "title": "Second",
                  "artist": "Owner 2",
                  "duration_ms": 200000,
                  "playlist_index": 4
                }
              ],
              "skipped_unavailable": 1
            }
            """.trimIndent(),
        )
        assertTrue(result is PreviewResult.Success)
        val preview = (result as PreviewResult.Success).preview
        assertEquals(PreviewKind.Playlist, preview.kind)
        assertEquals("Mix", preview.title)
        assertNull(preview.thumbnailUrl)
        assertEquals(listOf(2, 4), preview.entries.map { it.playlistIndex })
        assertEquals(1, preview.skippedUnavailable)
    }

    @Test
    fun mapsPreviewErrors() {
        assertEquals(
            PreviewResult.Failure(DownloadErrorKind.Offline),
            parsePreviewJson("""{"ok":false,"error":"offline"}"""),
        )
        assertEquals(
            PreviewResult.Failure(DownloadErrorKind.InvalidLink),
            parsePreviewJson("""{"ok":false,"error":"invalid"}"""),
        )
        assertEquals(
            PreviewResult.Failure(DownloadErrorKind.Unavailable),
            parsePreviewJson("""{"ok":false,"error":"unavailable"}"""),
        )
        assertEquals(
            PreviewResult.Failure(DownloadErrorKind.EmptyPlaylist),
            parsePreviewJson("""{"ok":false,"error":"empty_playlist"}"""),
        )
        assertEquals(
            PreviewResult.Failure(DownloadErrorKind.Storage),
            parsePreviewJson("""{"ok":false,"error":"storage"}"""),
        )
        assertEquals(
            PreviewResult.Failure(DownloadErrorKind.Extraction),
            parsePreviewJson("""{"ok":false,"error":"extraction"}"""),
        )
        assertEquals(
            PreviewResult.Failure(DownloadErrorKind.Extraction),
            parsePreviewJson("""{"ok":false,"error":"something_else"}"""),
        )
        assertEquals(
            PreviewResult.Failure(DownloadErrorKind.Extraction),
            parsePreviewJson("not json"),
        )
    }

    @Test
    fun parsesDownloadSuccessAndErrors() {
        val success = parseDownloadJson(
            """
            {
              "ok": true,
              "file": "/tmp/work/source.webm",
              "title": "Video Title",
              "artist": "Channel",
              "duration_ms": 180000,
              "thumbnail_url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
              "upload_year": 2024
            }
            """.trimIndent(),
        )
        assertTrue(success is DownloadParseResult.Success)
        val download = (success as DownloadParseResult.Success).download
        assertEquals(File("/tmp/work/source.webm"), download.file)
        assertEquals("Video Title", download.title)
        assertEquals("Channel", download.artist)
        assertEquals(180_000L, download.durationMs)
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            download.thumbnailUrl,
        )
        assertEquals(2024, download.uploadYear)

        assertEquals(
            DownloadParseResult.Cancelled,
            parseDownloadJson("""{"ok":false,"error":"cancelled"}"""),
        )
        assertEquals(
            DownloadParseResult.Failure(DownloadErrorKind.Offline),
            parseDownloadJson("""{"ok":false,"error":"offline"}"""),
        )
        assertEquals(
            DownloadParseResult.Failure(DownloadErrorKind.Unavailable),
            parseDownloadJson("""{"ok":false,"error":"unavailable"}"""),
        )
        assertEquals(
            DownloadParseResult.Failure(DownloadErrorKind.Storage),
            parseDownloadJson("""{"ok":false,"error":"storage"}"""),
        )
        assertEquals(
            DownloadParseResult.Failure(DownloadErrorKind.Extraction),
            parseDownloadJson("""{"ok":false,"error":"extraction"}"""),
        )
        assertEquals(
            DownloadParseResult.Failure(DownloadErrorKind.Extraction),
            parseDownloadJson("""{"ok":true,"file":""}"""),
        )
        assertEquals(
            DownloadParseResult.Failure(DownloadErrorKind.Extraction),
            parseDownloadJson("broken"),
        )
    }

    @Test
    fun detectsStorageFailureDiagnosticsWithoutExposingRawOutput() {
        assertTrue(isStorageFailureText("Error: No space left on device"))
        assertTrue(isStorageFailureText("ffmpeg: write failed (ENOSPC)"))
        assertTrue(isStorageFailureText("Disk quota exceeded"))
        assertFalse(isStorageFailureText("Invalid data found when processing input"))
    }
}
