package dev.benyamin.lethe.data.stats

import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsExporterTest {

    private val first = StatsEventRow(
        id = "event-1",
        trackId = "track-1",
        playedAtUtc = 1_781_553_600_000L,
        offsetMinutes = -180,
        listenedMs = 92_500L,
        completed = true,
        skipped = false,
        title = "Nightfall \"Live\"",
        artist = "Aria Dial",
        album = "Glass Harbor",
        genre = "Dream Pop",
        deviceId = "device-1",
    )

    private val second = StatsEventRow(
        id = "event-2",
        trackId = "track-2",
        playedAtUtc = 1_781_640_000_000L,
        offsetMinutes = 0,
        listenedMs = 5_000L,
        completed = false,
        skipped = true,
        title = "Skipped",
        artist = "North Arc",
        album = "Paper Sun",
        genre = null,
        deviceId = "device-1",
    )

    @Test
    fun jsonRoundTripKeepsEveryEventField() {
        val output = StringBuilder()

        StatsExportWriter.writeJson(
            out = output,
            exportedAt = "2026-06-16T00:00:00Z",
            events = listOf(first, second),
        )

        val root = Json.parseToJsonElement(output.toString()).jsonObject
        assertEquals(1, root.getValue("version").jsonPrimitive.int)
        assertEquals("2026-06-16T00:00:00Z", root.getValue("exportedAt").jsonPrimitive.content)
        val events = root.getValue("events").jsonArray
        assertEquals(2, events.size)

        val event = events[0].jsonObject
        assertEquals("event-1", event.getValue("id").jsonPrimitive.content)
        assertEquals("track-1", event.getValue("trackId").jsonPrimitive.content)
        assertEquals("2026-06-15T20:00:00Z", event.getValue("playedAt").jsonPrimitive.content)
        assertEquals(-180, event.getValue("offsetMinutes").jsonPrimitive.int)
        assertEquals(92_500L, event.getValue("listenedMs").jsonPrimitive.long)
        assertTrue(event.getValue("completed").jsonPrimitive.boolean)
        assertEquals(false, event.getValue("skipped").jsonPrimitive.boolean)
        assertEquals("Nightfall \"Live\"", event.getValue("title").jsonPrimitive.content)
        assertEquals("Aria Dial", event.getValue("artist").jsonPrimitive.content)
        assertEquals("Glass Harbor", event.getValue("album").jsonPrimitive.content)
        assertEquals("Dream Pop", event.getValue("genre").jsonPrimitive.content)
        assertEquals("device-1", event.getValue("deviceId").jsonPrimitive.content)

        val skipped = events[1].jsonObject
        assertEquals(JsonNull, skipped.getValue("genre"))
        assertTrue(skipped.getValue("skipped").jsonPrimitive.boolean)
    }

    @Test
    fun jsonEscapesControlCharacters() {
        val event = first.copy(title = "Line\nBreak\tTab\\Slash\u0001")

        val output = StringBuilder()
        StatsExportWriter.writeJson(output, "2026-06-16T00:00:00Z", listOf(event))

        val parsed = Json.parseToJsonElement(output.toString())
            .jsonObject
            .getValue("events")
            .jsonArray
            .single()
            .jsonObject
        assertEquals("Line\nBreak\tTab\\Slash\u0001", parsed.getValue("title").jsonPrimitive.content)
    }

    @Test
    fun emptyHistoryProducesValidJson() {
        val output = StringBuilder()

        StatsExportWriter.writeJson(output, "2026-06-16T00:00:00Z", emptyList())

        val root = Json.parseToJsonElement(output.toString()).jsonObject
        assertEquals(0, root.getValue("events").jsonArray.size)
    }

    @Test
    fun csvWritesHeaderAndColumnsInOrder() {
        val rows = listOf(
            StatsDailyRow(
                date = "2026-06-15",
                plays = 3,
                listeningSeconds = 420L,
                completedPlays = 2,
                skippedPlays = 1,
                uniqueArtists = 4,
                uniqueAlbums = 5,
                uniqueTracks = 6,
            ),
            StatsDailyRow(
                date = "2026-06-16",
                plays = 0,
                listeningSeconds = 9L,
                completedPlays = 0,
                skippedPlays = 1,
                uniqueArtists = 0,
                uniqueAlbums = 0,
                uniqueTracks = 0,
            ),
        )
        val output = StringBuilder()

        StatsExportWriter.writeCsv(output, rows)

        assertEquals(
            "date,plays,listening_seconds,completed_plays,skipped_plays," +
                "unique_artists,unique_albums,unique_tracks\n" +
                "2026-06-15,3,420,2,1,4,5,6\n" +
                "2026-06-16,0,9,0,1,0,0,0\n",
            output.toString(),
        )
    }

    @Test
    fun namesCarryTheExportDate() {
        val date = LocalDate.of(2026, 6, 15)

        assertEquals("lethe-stats-raw-20260615.json", StatsExportNames.json(date))
        assertEquals("lethe-stats-daily-20260615.csv", StatsExportNames.csv(date))
    }
}
