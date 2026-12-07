package dev.benyamin.lethe.data.stats

import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** One raw play event, shaped for the JSON export. */
data class StatsEventRow(
    val id: String,
    val trackId: String,
    val playedAtUtc: Long,
    val offsetMinutes: Int,
    val listenedMs: Long,
    val completed: Boolean,
    val skipped: Boolean,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String?,
    val deviceId: String,
)

/** One local day of aggregate totals, shaped for the CSV export. */
data class StatsDailyRow(
    val date: String,
    val plays: Int,
    val listeningSeconds: Long,
    val completedPlays: Int,
    val skippedPlays: Int,
    val uniqueArtists: Int,
    val uniqueAlbums: Int,
    val uniqueTracks: Int,
)

/**
 * Formats the export payloads without loading the history into a list. The
 * caller streams one row at a time from a database cursor.
 */
internal object StatsExportWriter {

    fun jsonHeader(exportedAt: String): String = buildString {
        append("{\n")
        append("  \"version\": 1,\n")
        append("  \"exportedAt\": ")
        appendJsonString(exportedAt)
        append(",\n")
        append("  \"events\": [")
    }

    fun jsonEvent(event: StatsEventRow): String = buildString {
        append('{')
        appendField("id", event.id, first = true)
        appendField("trackId", event.trackId)
        appendField("playedAt", Instant.ofEpochMilli(event.playedAtUtc).toString())
        appendField("offsetMinutes", event.offsetMinutes)
        appendField("listenedMs", event.listenedMs)
        appendField("completed", event.completed)
        appendField("skipped", event.skipped)
        appendField("title", event.title)
        appendField("artist", event.artist)
        appendField("album", event.album)
        appendNullableField("genre", event.genre)
        appendField("deviceId", event.deviceId)
        append('}')
    }

    fun jsonFooter(): String = "\n  ]\n}\n"

    fun writeJson(out: Appendable, exportedAt: String, events: Iterable<StatsEventRow>) {
        out.append(jsonHeader(exportedAt))
        events.forEachIndexed { index, event ->
            if (index > 0) out.append(',')
            out.append("\n    ").append(jsonEvent(event))
        }
        out.append(jsonFooter())
    }

    fun csvHeader(): String = CSV_HEADER

    fun csvRow(row: StatsDailyRow): String = buildString {
        append(row.date)
        append(',').append(row.plays)
        append(',').append(row.listeningSeconds)
        append(',').append(row.completedPlays)
        append(',').append(row.skippedPlays)
        append(',').append(row.uniqueArtists)
        append(',').append(row.uniqueAlbums)
        append(',').append(row.uniqueTracks)
        append('\n')
    }

    fun writeCsv(out: Appendable, days: Iterable<StatsDailyRow>) {
        out.append(csvHeader())
        days.forEach { row -> out.append(csvRow(row)) }
    }

    private fun StringBuilder.appendField(name: String, value: String, first: Boolean = false) {
        if (!first) append(',')
        append('"').append(name).append("\":")
        appendJsonString(value)
    }

    private fun StringBuilder.appendField(name: String, value: Long, first: Boolean = false) {
        if (!first) append(',')
        append('"').append(name).append("\":").append(value)
    }

    private fun StringBuilder.appendField(name: String, value: Int, first: Boolean = false) {
        appendField(name, value.toLong(), first)
    }

    private fun StringBuilder.appendField(name: String, value: Boolean, first: Boolean = false) {
        if (!first) append(',')
        append('"').append(name).append("\":").append(value)
    }

    private fun StringBuilder.appendNullableField(name: String, value: String?, first: Boolean = false) {
        if (!first) append(',')
        append('"').append(name).append("\":")
        if (value == null) append("null") else appendJsonString(value)
    }

    private fun StringBuilder.appendJsonString(value: String) {
        append('"')
        value.forEach { character ->
            when (character) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (character < ' ') {
                    append("\\u").append(character.code.toString(16).padStart(4, '0'))
                } else {
                    append(character)
                }
            }
        }
        append('"')
    }

    private const val CSV_HEADER =
        "date,plays,listening_seconds,completed_plays,skipped_plays," +
            "unique_artists,unique_albums,unique_tracks\n"
}

internal object StatsExportNames {

    fun json(date: LocalDate): String =
        "lethe-stats-raw-${date.format(DateTimeFormatter.BASIC_ISO_DATE)}.json"

    fun csv(date: LocalDate): String =
        "lethe-stats-daily-${date.format(DateTimeFormatter.BASIC_ISO_DATE)}.csv"
}
