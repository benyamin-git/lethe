package dev.benyamin.lethe.data.stats

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room3.useReaderConnection
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.util.Clock
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A document created inside a user-picked tree, kept open for streaming. */
data class StatsExportDocument(
    val uri: Uri,
    val output: OutputStream,
)

interface StatsExportTarget {
    fun create(name: String, mimeType: String): StatsExportDocument
}

fun interface StatsExportTargets {
    fun open(treeUri: Uri): StatsExportTarget
}

/**
 * Streams the local play history into the folder the user picked. JSON keeps
 * one raw record per attempt; CSV is aggregated per local day by SQLite. No
 * export ever loads the whole history into memory.
 */
@Singleton
class StatsExporter @Inject constructor(
    private val database: LetheDatabase,
    private val clock: Clock,
    private val targets: StatsExportTargets,
) {

    suspend fun exportJson(
        treeUri: Uri,
        onProgress: (Int) -> Unit = {},
    ): Uri = withContext(Dispatchers.IO) {
        val now = clock.now()
        val date = exportDate(now)
        val document = targets.open(treeUri)
            .create(StatsExportNames.json(date), MIME_JSON)
        val exportedAt = Instant.ofEpochMilli(now).toString()

        document.output.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.append(StatsExportWriter.jsonHeader(exportedAt))
            var count = 0
            database.useReaderConnection { connection ->
                connection.usePrepared(JSON_EVENTS_SQL) { statement ->
                    while (statement.step()) {
                        if (count > 0) writer.append(',')
                        writer.append("\n    ")
                        writer.append(
                            StatsExportWriter.jsonEvent(
                                StatsEventRow(
                                    id = statement.getText(0),
                                    trackId = statement.getText(1),
                                    playedAtUtc = statement.getLong(2),
                                    offsetMinutes = statement.getInt(3),
                                    listenedMs = statement.getLong(4),
                                    completed = statement.getBoolean(5),
                                    skipped = statement.getBoolean(6),
                                    title = statement.getText(7),
                                    artist = statement.getText(8),
                                    album = statement.getText(9),
                                    genre = if (statement.isNull(10)) null else statement.getText(10),
                                    deviceId = statement.getText(11),
                                ),
                            ),
                        )
                        count++
                        onProgress(count)
                    }
                }
            }
            writer.append(StatsExportWriter.jsonFooter())
        }
        document.uri
    }

    suspend fun exportCsv(
        treeUri: Uri,
        onProgress: (Int) -> Unit = {},
    ): Uri = withContext(Dispatchers.IO) {
        val date = exportDate(clock.now())
        val document = targets.open(treeUri)
            .create(StatsExportNames.csv(date), MIME_CSV)

        document.output.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.append(StatsExportWriter.csvHeader())
            var count = 0
            database.useReaderConnection { connection ->
                connection.usePrepared(DAILY_TOTALS_SQL) { statement ->
                    while (statement.step()) {
                        writer.append(
                            StatsExportWriter.csvRow(
                                StatsDailyRow(
                                    date = statement.getText(0),
                                    plays = statement.getInt(1),
                                    listeningSeconds = statement.getLong(2),
                                    completedPlays = statement.getInt(3),
                                    skippedPlays = statement.getInt(4),
                                    uniqueArtists = statement.getInt(5),
                                    uniqueAlbums = statement.getInt(6),
                                    uniqueTracks = statement.getInt(7),
                                ),
                            ),
                        )
                        count++
                        onProgress(count)
                    }
                }
            }
        }
        document.uri
    }

    private fun exportDate(now: Long) = Instant.ofEpochMilli(now)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()

    private companion object {
        const val MIME_JSON = "application/json"
        const val MIME_CSV = "text/csv"

        const val JSON_EVENTS_SQL = """
            SELECT id, trackId, playedAtUtc, offsetMinutes, listenedMs, completed, skipped,
                   titleSnapshot, artistSnapshot, albumSnapshot, genreSnapshot, deviceId
            FROM play_events
            ORDER BY playedAtUtc, id
        """

        // Qualifying plays exclude skips, matching the dashboard. Listening time covers
        // every recorded millisecond, including the part heard before a skip.
        const val DAILY_TOTALS_SQL = """
            SELECT
                date(e.playedAtUtc / 1000 + e.offsetMinutes * 60, 'unixepoch') AS day,
                SUM(CASE WHEN e.skipped = 0 THEN 1 ELSE 0 END) AS plays,
                SUM(e.listenedMs) / 1000 AS listeningSeconds,
                SUM(CASE WHEN e.completed = 1 THEN 1 ELSE 0 END) AS completedPlays,
                SUM(CASE WHEN e.skipped = 1 THEN 1 ELSE 0 END) AS skippedPlays,
                COUNT(DISTINCT CASE WHEN e.skipped = 0 THEN
                    CASE WHEN t.id IS NULL THEN e.artistSnapshot ELSE t.artist END
                END) AS uniqueArtists,
                COUNT(DISTINCT CASE WHEN e.skipped = 0 THEN
                    CASE WHEN t.id IS NULL THEN e.artistSnapshot || '|' || e.albumSnapshot
                         ELSE COALESCE(NULLIF(t.albumArtist, ''), t.artist) || '|' || t.album END
                END) AS uniqueAlbums,
                COUNT(DISTINCT CASE WHEN e.skipped = 0 THEN e.trackId END) AS uniqueTracks
            FROM play_events e
            LEFT JOIN tracks t ON t.id = e.trackId
            GROUP BY day
            ORDER BY day
        """
    }
}

@Singleton
class AndroidStatsExportTargets @Inject constructor(
    @ApplicationContext private val context: Context,
) : StatsExportTargets {

    override fun open(treeUri: Uri): StatsExportTarget {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Cannot open the selected folder")
        return object : StatsExportTarget {
            override fun create(name: String, mimeType: String): StatsExportDocument {
                val file = root.findFile(name)
                    ?: root.createFile(mimeType, name)
                    ?: error("Cannot create $name")
                val output = context.contentResolver.openOutputStream(file.uri, "wt")
                    ?: error("Cannot write $name")
                return StatsExportDocument(file.uri, output)
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StatsExportModule {

    @Binds
    @Singleton
    abstract fun bindStatsExportTargets(
        targets: AndroidStatsExportTargets,
    ): StatsExportTargets
}
