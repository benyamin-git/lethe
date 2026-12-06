package dev.benyamin.lethe.db

import androidx.room3.Room
import androidx.room3.testing.MigrationTestHelper
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.MIGRATION_1_2
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = InstrumentationRegistry.getInstrumentation().targetContext
            .getDatabasePath("migration-helper.db"),
        driver = AndroidSQLiteDriver(),
        databaseClass = LetheDatabase::class,
    )

    @Test
    fun databaseIsVersionTwoAndCreatesEveryTable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "migration-test.db"
        context.deleteDatabase(databaseName)

        val database = Room.databaseBuilder(
            context,
            LetheDatabase::class.java,
            databaseName,
        ).addMigrations(MIGRATION_1_2).build()

        try {
            runBlocking {
                database.useWriterConnection { connection ->
                    connection.usePrepared("PRAGMA user_version") { statement ->
                        assertTrue(statement.step())
                        assertEquals(2L, statement.getLong(0))
                    }

                    val tables = buildList {
                        connection.usePrepared(
                            "SELECT name FROM sqlite_master WHERE type = 'table'",
                        ) { statement ->
                            while (statement.step()) {
                                add(statement.getText(0))
                            }
                        }
                    }

                    assertTrue(
                        tables.containsAll(
                            listOf(
                                "tracks",
                                "tracks_fts",
                                "playlists",
                                "playlist_items",
                                "play_events",
                                "devices",
                                "conflicts",
                                "exclusions",
                                "folders",
                                "queue_items",
                                "player_state",
                                "sync_state",
                                "blob_transfers",
                                "blob_trash",
                            ),
                        ),
                    )
                }
            }
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFromOneToTwoPreservesTracksAndPlaylistsAndBuildsFtsIndex() = runBlocking {
        // The helper keeps its file between runs; a stale database would make
        // createDatabase(1) fail before the migration gets a chance to run.
        InstrumentationRegistry.getInstrumentation().targetContext
            .deleteDatabase("migration-helper.db")
        val versionOne = helper.createDatabase(1)
        versionOne.execSQL(
            """
            INSERT INTO playlists (id, name, description, createdAt, updatedAt, baseRevision, dirty, deletedAt)
            VALUES ('playlist', 'Road Trip', NULL, 1000, 1000, NULL, 1, NULL)
            """.trimIndent(),
        )
        versionOne.execSQL(
            """
            INSERT INTO tracks (
                id, title, artist, album, albumArtist, year, trackNo, discNo, genre,
                composer, comment, durationMs, format, sampleRate, channels, bitRate,
                relativePath, filePath, fileSize, blobHash, artworkHash, importedAt,
                addedAt, updatedAt, lastPlayedAt, baseRevision, dirty, deletedAt
            ) VALUES (
                'track', 'Migrated Song', 'Artist', 'Album', 'Artist', 2026, 1, 1, 'Rock',
                NULL, NULL, 180000, 'flac', 44100, 2, 320000,
                'Root/track.flac', '/music/Root/track.flac', 1000, 'blob', NULL, 1000,
                1000, 1000, NULL, NULL, 1, NULL
            )
            """.trimIndent(),
        )

        val migrated = helper.runMigrationsAndValidate(2, listOf(MIGRATION_1_2))

        assertEquals(1L, migrated.queryLong("SELECT COUNT(*) FROM tracks"))
        assertEquals(1L, migrated.queryLong("SELECT COUNT(*) FROM playlists"))
        assertEquals(
            "Migrated Song",
            migrated.queryString(
                "SELECT title FROM tracks_fts WHERE tracks_fts MATCH 'migrat*'",
            ),
        )
        assertEquals(
            1L,
            migrated.queryLong(
                "SELECT COUNT(*) FROM sqlite_master " +
                    "WHERE type = 'index' AND name = 'index_playlists_name'",
            ),
        )
    }

    private fun SQLiteConnection.queryLong(sql: String): Long =
        prepare(sql).use { statement ->
            assertTrue(statement.step())
            statement.getLong(0)
        }

    private fun SQLiteConnection.queryString(sql: String): String =
        prepare(sql).use { statement ->
            assertTrue(statement.step())
            statement.getText(0)
        }
}
