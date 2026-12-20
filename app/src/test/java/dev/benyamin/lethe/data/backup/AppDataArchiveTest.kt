package dev.benyamin.lethe.data.backup

import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppDataArchiveTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val clock = Clock { 1_760_000_000_000L }

    @Test
    fun roundTripRestoresTracksPlaylistsEventsSettingsAndArtwork() = runBlocking {
        val source = FakeArchiveStore()
        val audio = temporaryFolder.newFile("song.flac").apply {
            writeBytes(ByteArray(321) { index -> index.toByte() })
        }
        val artwork = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            1, 2, 3, 4,
        )
        val artworkHash = sha256(artwork)
        val track = trackEntity(
            id = "track-1",
            filePath = audio.absolutePath,
            artworkHash = artworkHash,
        ).copy(
            fileSize = audio.length(),
            blobHash = "blob-1",
            baseRevision = 4L,
            dirty = false,
            updatedAt = 1_500L,
            favourite = true,
            youtubeId = "dQw4w9WgXcQ",
        )
        val tombstone = trackEntity(id = "track-2", filePath = "").copy(
            deletedAt = 1_700L,
            updatedAt = 1_700L,
            blobHash = "blob-2",
        )
        val playlist = PlaylistEntity(
            id = "playlist-1",
            name = "Road",
            description = "Night drive",
            createdAt = 1_000L,
            updatedAt = 1_100L,
            baseRevision = 2L,
            dirty = false,
            deletedAt = null,
        )
        val items = listOf(
            PlaylistItemEntity("item-2", playlist.id, "track-2", 2.0, 1_050L),
            PlaylistItemEntity("item-1", playlist.id, "track-1", 1.0, 1_040L),
        )
        val event = PlayEventEntity(
            id = "event-1",
            trackId = "track-1",
            deviceId = "device-1",
            playedAtUtc = 1_600L,
            offsetMinutes = 60,
            durationMs = 180_000L,
            listenedMs = 170_000L,
            completed = true,
            skipped = false,
            titleSnapshot = "Song",
            artistSnapshot = "Artist",
            albumSnapshot = "Album",
            genreSnapshot = "Rock",
            artworkHashSnapshot = artworkHash,
            createdAt = 1_600L,
            synced = true,
        )
        source.tracks += listOf(track, tombstone)
        source.playlists += playlist
        source.items += items
        source.events += event
        source.artwork[artworkHash] = artwork
        source.audio[track.relativePath] = audio
        source.settings += listOf(
            ArchivePreference("theme", "string", "Dark"),
            ArchivePreference("pause_on_headphone_disconnect", "boolean", "false"),
            ArchivePreference("recent_searches", "string_set", """["moon","night"]"""),
        )

        val archiveBytes = ByteArrayOutputStream().also { output ->
            AppDataArchive(source, clock).exportTo(output)
        }.toByteArray()

        val preview = AppDataArchive(source, clock)
            .preview(ByteArrayInputStream(archiveBytes))
        assertEquals(2, preview.tracks)
        assertEquals(1, preview.playlists)
        assertEquals(1, preview.playEvents)
        assertEquals(1, preview.artwork)
        assertEquals("Pixel 9", preview.manifest.deviceName)
        assertEquals(APP_DATA_VERSION, preview.manifest.version)

        val target = FakeArchiveStore()
        target.audio[track.relativePath] = audio
        val result = AppDataArchive(target, clock)
            .importFrom({ ByteArrayInputStream(archiveBytes) })

        assertTrue(result is RestoreResult.Success)
        result as RestoreResult.Success
        assertEquals(2, result.tracks)
        assertEquals(1, result.playlists)
        assertEquals(1, result.playEvents)
        assertEquals(1, result.artwork)

        assertEquals(listOf(track, tombstone), target.tracks)
        assertTrue(target.tracks.first { restored -> restored.id == "track-1" }.favourite)
        assertEquals(listOf(playlist), target.playlists)
        assertEquals(items.sortedBy { item -> item.position }, target.items)
        assertEquals(listOf(event), target.events)
        assertEquals(source.settings, target.settings)
        assertArrayEquals(artwork, target.artwork[artworkHash])
    }

    @Test
    fun missingAudioIsRestoredAsAMissingTrackWithItsBlobHash() = runBlocking {
        val source = FakeArchiveStore()
        val track = trackEntity(id = "track-1", filePath = "/gone/song.flac").copy(
            blobHash = "blob-1",
            fileSize = 999L,
        )
        source.tracks += track

        val bytes = ByteArrayOutputStream().also { output ->
            AppDataArchive(source, clock).exportTo(output)
        }.toByteArray()
        val target = FakeArchiveStore()

        val result = AppDataArchive(target, clock)
            .importFrom({ ByteArrayInputStream(bytes) })

        assertTrue(result is RestoreResult.Success)
        val restored = target.tracks.single()
        assertEquals("", restored.filePath)
        assertEquals("blob-1", restored.blobHash)
        assertEquals(999L, restored.fileSize)
    }

    @Test
    fun incompatibleVersionIsRejectedBeforeAnythingChanges() = runBlocking {
        val bytes = zipOf(
            mapOf(
                "manifest.json" to manifestJson(version = 4),
            ),
        )
        val target = FakeArchiveStore().apply {
            tracks += trackEntity(id = "existing")
        }

        val result = AppDataArchive(target, clock)
            .importFrom({ ByteArrayInputStream(bytes) })

        assertEquals(RestoreResult.Rejected(RestoreRejection.Version), result)
        assertEquals(0, target.replaceCount)
        assertEquals(listOf("existing"), target.tracks.map { track -> track.id })
    }

    @Test
    fun aVersionOneArchiveImportsTracksWithoutFavourite() = runBlocking {
        val tracksJson = """
            [{
              "id": "old",
              "title": "Old Song",
              "artist": "Artist",
              "album": "Album",
              "albumArtist": "Artist",
              "durationMs": 1000,
              "format": "mp3",
              "relativePath": "Root/old.mp3",
              "fileSize": 1,
              "importedAt": 1,
              "addedAt": 1,
              "updatedAt": 1,
              "dirty": false
            }]
        """.trimIndent().encodeToByteArray()
        val bytes = zipOf(
            mapOf(
                "manifest.json" to manifestJson(version = 1),
                "tracks.json" to tracksJson,
                "playlists.json" to "[]".encodeToByteArray(),
                "play_events.json" to "[]".encodeToByteArray(),
                "settings.json" to "[]".encodeToByteArray(),
            ),
        )
        val target = FakeArchiveStore()

        val result = AppDataArchive(target, clock)
            .importFrom({ ByteArrayInputStream(bytes) })

        assertTrue(result is RestoreResult.Success)
        assertFalse(target.tracks.single().favourite)
    }

    @Test
    fun aVersionTwoArchiveImportsTracksWithoutYoutubeId() = runBlocking {
        val tracksJson = """
            [{
              "id": "old",
              "title": "Old Song",
              "artist": "Artist",
              "album": "Album",
              "albumArtist": "Artist",
              "durationMs": 1000,
              "format": "mp3",
              "relativePath": "Root/old.mp3",
              "fileSize": 1,
              "importedAt": 1,
              "addedAt": 1,
              "updatedAt": 1,
              "dirty": false,
              "favourite": true
            }]
        """.trimIndent().encodeToByteArray()
        val bytes = zipOf(
            mapOf(
                "manifest.json" to manifestJson(version = 2),
                "tracks.json" to tracksJson,
                "playlists.json" to "[]".encodeToByteArray(),
                "play_events.json" to "[]".encodeToByteArray(),
                "settings.json" to "[]".encodeToByteArray(),
            ),
        )
        val target = FakeArchiveStore()

        val result = AppDataArchive(target, clock)
            .importFrom({ ByteArrayInputStream(bytes) })

        assertTrue(result is RestoreResult.Success)
        val restored = target.tracks.single()
        assertTrue(restored.favourite)
        assertNull(restored.youtubeId)
    }

    @Test
    fun aForeignArchiveIsRejectedAsTheWrongFormat() = runBlocking {
        val bytes = zipOf(
            mapOf(
                "manifest.json" to manifestJson(version = 1, format = "something-else"),
            ),
        )

        val result = AppDataArchive(FakeArchiveStore(), clock)
            .importFrom({ ByteArrayInputStream(bytes) })

        assertEquals(RestoreResult.Rejected(RestoreRejection.Format), result)
    }

    @Test
    fun brokenMetadataIsRejectedAsCorrupt() = runBlocking {
        val bytes = zipOf(
            mapOf(
                "manifest.json" to manifestJson(version = 1),
                "tracks.json" to "{not json".encodeToByteArray(),
                "playlists.json" to "[]".encodeToByteArray(),
                "play_events.json" to "[]".encodeToByteArray(),
                "settings.json" to "[]".encodeToByteArray(),
            ),
        )

        val result = AppDataArchive(FakeArchiveStore(), clock)
            .importFrom({ ByteArrayInputStream(bytes) })

        assertEquals(RestoreResult.Rejected(RestoreRejection.Corrupt), result)
    }

    @Test
    fun tokenAndDeviceKeysAreNotExportedAndExclusionsSurviveARestore() = runBlocking {
        val source = FakeArchiveStore()
        source.settings += listOf(
            ArchivePreference("theme", "string", "Dark"),
            ArchivePreference("sync_token", "string", "secret-token"),
            ArchivePreference("device_id", "string", "server-device-id"),
            ArchivePreference("server_config", "string", """{"url":"http://home"}"""),
        )
        source.tracks += trackEntity(id = "track-1")

        val bytes = ByteArrayOutputStream().also { output ->
            AppDataArchive(source, clock).exportTo(output)
        }.toByteArray()

        val settingsJson = readEntry(bytes, "settings.json").orEmpty()
        assertTrue(settingsJson.contains("theme"))
        assertFalse(settingsJson.contains("sync_token"))
        assertFalse(settingsJson.contains("secret-token"))
        assertFalse(settingsJson.contains("device_id"))
        assertFalse(settingsJson.contains("server-device-id"))
        assertFalse(settingsJson.contains("server_config"))

        val target = FakeArchiveStore().apply {
            deviceId = "this-device"
            exclusions += "track-excluded"
        }
        val result = AppDataArchive(target, clock)
            .importFrom({ ByteArrayInputStream(bytes) })

        assertTrue(result is RestoreResult.Success)
        assertEquals("this-device", target.deviceId)
        assertEquals(setOf("track-excluded"), target.exclusions)
        assertEquals(listOf(ArchivePreference("theme", "string", "Dark")), target.settings)
    }

    @Test
    fun malformedPreferenceValuesAreSkippedInsteadOfFailingTheRestore() = runBlocking {
        val source = FakeArchiveStore()
        source.settings += listOf(
            ArchivePreference("theme", "string", "Oled"),
            ArchivePreference("pause_on_headphone_disconnect", "boolean", "not-a-boolean"),
            ArchivePreference("recent_searches", "string_set", "not-json"),
        )

        val bytes = ByteArrayOutputStream().also { output ->
            AppDataArchive(source, clock).exportTo(output)
        }.toByteArray()
        val target = FakeArchiveStore()

        val result = AppDataArchive(target, clock)
            .importFrom({ ByteArrayInputStream(bytes) })

        assertTrue(result is RestoreResult.Success)
        assertEquals(listOf(ArchivePreference("theme", "string", "Oled")), target.settings)
    }

    private fun manifestJson(
        version: Int,
        format: String = APP_DATA_FORMAT,
    ): ByteArray = """
        {
          "format": "$format",
          "version": $version,
          "exportedAt": "2026-12-07T10:00:00Z",
          "appVersion": "0.1.0",
          "deviceName": "Pixel 9"
        }
    """.trimIndent().encodeToByteArray()

    private fun zipOf(entries: Map<String, ByteArray>): ByteArray =
        ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                entries.forEach { (name, bytes) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
        }.toByteArray()

    private fun readEntry(bytes: ByteArray, name: String): String? {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: return null
                if (entry.name == name) {
                    return zip.readBytes().decodeToString()
                }
                zip.closeEntry()
            }
        }
    }
}

private class FakeArchiveStore : ArchiveStore {

    val tracks = mutableListOf<TrackEntity>()
    val playlists = mutableListOf<PlaylistEntity>()
    val items = mutableListOf<PlaylistItemEntity>()
    val events = mutableListOf<PlayEventEntity>()
    val settings = mutableListOf<ArchivePreference>()
    val artwork = mutableMapOf<String, ByteArray>()
    val audio = mutableMapOf<String, File>()

    var deviceId = "device-1"
    val exclusions = mutableSetOf<String>()
    var replaceCount = 0

    override suspend fun snapshot(): ArchiveSnapshot = ArchiveSnapshot(
        tracks = tracks.toList(),
        playlists = playlists.toList(),
        playlistItems = items.toList(),
        playEvents = events.toList(),
        settings = settings.toList(),
    )

    override suspend fun deviceName(): String = "Pixel 9"

    override suspend fun audioFilePath(relativePath: String, fileSize: Long): String {
        val file = audio[relativePath] ?: return ""
        return if (file.isFile && file.length() == fileSize) file.absolutePath else ""
    }

    override suspend fun replace(snapshot: ArchiveSnapshot) {
        replaceCount++
        tracks.clear()
        tracks += snapshot.tracks
        playlists.clear()
        playlists += snapshot.playlists
        items.clear()
        items += snapshot.playlistItems
        events.clear()
        events += snapshot.playEvents
        settings.clear()
        settings += snapshot.settings
    }

    override suspend fun readArtwork(hash: String): ByteArray? = artwork[hash]

    override suspend fun writeArtwork(hash: String, bytes: ByteArray) {
        artwork[hash] = bytes
    }
}
