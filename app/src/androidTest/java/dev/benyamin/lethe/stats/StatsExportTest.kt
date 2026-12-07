package dev.benyamin.lethe.stats

import android.net.Uri
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.stats.StatsExportDocument
import dev.benyamin.lethe.data.stats.StatsExporter
import dev.benyamin.lethe.data.stats.StatsExportTarget
import dev.benyamin.lethe.data.stats.StatsExportTargets
import dev.benyamin.lethe.util.Clock
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class StatsExportTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var database: LetheDatabase

    private val exportRoot = File(
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
        "stats-export-test",
    )

    private val now = LocalDate.of(2026, 6, 20)
        .atTime(12, 0)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()

    private val exporter by lazy {
        StatsExporter(
            database = database,
            clock = Clock { now },
            targets = StatsExportTargets { DirectoryTarget(exportRoot) },
        )
    }

    @Before
    fun setUp() {
        hiltRule.inject()
        exportRoot.deleteRecursively()
        exportRoot.mkdirs()
        runBlocking {
            clearEvents()
            database.trackDao().deleteTracks(listOf(LIVE_TRACK_ID, GONE_TRACK_ID))
            database.trackDao().upsert(liveTrack())
            insertEvents()
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            clearEvents()
            database.trackDao().deleteTracks(listOf(LIVE_TRACK_ID, GONE_TRACK_ID))
            exportRoot.deleteRecursively()
        }
    }

    @Test
    fun jsonExportParsesBackWithRawSnapshots() = runBlocking {
        val uri = exporter.exportJson(Uri.parse("content://test/tree"))

        val file = File(uri.path!!)
        assertTrue(file.name.matches(Regex("""lethe-stats-raw-\d{8}\.json""")))
        val root = Json.parseToJsonElement(file.readText()).jsonObject
        assertEquals(1, root.getValue("version").jsonPrimitive.int)
        assertTrue(root.getValue("exportedAt").jsonPrimitive.content.isNotBlank())
        val events = root.getValue("events").jsonArray
        assertEquals(4, events.size)

        val first = events[0].jsonObject
        assertEquals("export-event-1", first.getValue("id").jsonPrimitive.content)
        assertEquals(LIVE_TRACK_ID, first.getValue("trackId").jsonPrimitive.content)
        assertEquals("Snapshot Title", first.getValue("title").jsonPrimitive.content)
        assertEquals("Snapshot Artist", first.getValue("artist").jsonPrimitive.content)
        assertEquals("Snapshot Album", first.getValue("album").jsonPrimitive.content)
        assertEquals("2026-06-15T20:00:00Z", first.getValue("playedAt").jsonPrimitive.content)
        assertEquals(0, first.getValue("offsetMinutes").jsonPrimitive.int)
        assertTrue(first.getValue("completed").jsonPrimitive.content.toBoolean())
        assertEquals("device-test", first.getValue("deviceId").jsonPrimitive.content)
    }

    @Test
    fun csvExportGroupsByLocalDay() = runBlocking {
        val uri = exporter.exportCsv(Uri.parse("content://test/tree"))

        val file = File(uri.path!!)
        assertTrue(file.name.matches(Regex("""lethe-stats-daily-\d{8}\.csv""")))
        val lines = file.readLines()
        assertEquals(
            "date,plays,listening_seconds,completed_plays,skipped_plays," +
                "unique_artists,unique_albums,unique_tracks",
            lines[0],
        )
        assertEquals("2026-06-15,2,90,1,0,2,2,2", lines[1])
        assertEquals("2026-06-16,1,29,0,1,1,1,1", lines[2])
        assertEquals(3, lines.size)
    }

    private suspend fun clearEvents() {
        database.useWriterConnection { connection ->
            connection.usePrepared("DELETE FROM play_events") { statement ->
                statement.step()
            }
        }
    }

    private suspend fun insertEvents() {
        database.playEventDao().insertAll(
            listOf(
                event(
                    id = "export-event-1",
                    trackId = LIVE_TRACK_ID,
                    date = "2026-06-15",
                    hour = 20,
                    listenedMs = 60_000L,
                    completed = true,
                    skipped = false,
                ),
                event(
                    id = "export-event-2",
                    trackId = GONE_TRACK_ID,
                    date = "2026-06-15",
                    hour = 21,
                    listenedMs = 30_500L,
                    completed = false,
                    skipped = false,
                    title = "Gone Title",
                    artist = "Gone Artist",
                    album = "Gone Album",
                ),
                event(
                    id = "export-event-3",
                    trackId = LIVE_TRACK_ID,
                    date = "2026-06-16",
                    hour = 20,
                    listenedMs = 10_000L,
                    completed = false,
                    skipped = true,
                ),
                event(
                    id = "export-event-4",
                    trackId = LIVE_TRACK_ID,
                    date = "2026-06-16",
                    hour = 21,
                    listenedMs = 19_500L,
                    completed = false,
                    skipped = false,
                ),
            ),
        )
    }

    private fun event(
        id: String,
        trackId: String,
        date: String,
        hour: Int,
        listenedMs: Long,
        completed: Boolean,
        skipped: Boolean,
        title: String = "Snapshot Title",
        artist: String = "Snapshot Artist",
        album: String = "Snapshot Album",
    ) = PlayEventEntity(
        id = id,
        trackId = trackId,
        deviceId = "device-test",
        playedAtUtc = LocalDate.parse(date).atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
        offsetMinutes = 0,
        durationMs = 240_000L,
        listenedMs = listenedMs,
        completed = completed,
        skipped = skipped,
        titleSnapshot = title,
        artistSnapshot = artist,
        albumSnapshot = album,
        genreSnapshot = "Snapshot Genre",
        artworkHashSnapshot = null,
        createdAt = 0L,
        synced = false,
    )

    private fun liveTrack() = TrackEntity(
        id = LIVE_TRACK_ID,
        title = "Live Title",
        artist = "Live Artist",
        album = "Live Album",
        albumArtist = "Live Artist",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Live Genre",
        composer = null,
        comment = null,
        durationMs = 240_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "ExportStats/$LIVE_TRACK_ID.flac",
        filePath = "/music/ExportStats/$LIVE_TRACK_ID.flac",
        fileSize = 1_000L,
        blobHash = "blob-$LIVE_TRACK_ID",
        artworkHash = null,
        importedAt = 0L,
        addedAt = 0L,
        updatedAt = 0L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )

    private companion object {
        const val LIVE_TRACK_ID = "export-live-track"
        const val GONE_TRACK_ID = "export-gone-track"
    }
}

private class DirectoryTarget(private val root: File) : StatsExportTarget {

    override fun create(name: String, mimeType: String): StatsExportDocument {
        val file = File(root, name)
        val output: OutputStream = FileOutputStream(file)
        return StatsExportDocument(Uri.fromFile(file), output)
    }
}
