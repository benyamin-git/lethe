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
import dev.benyamin.lethe.data.db.MIGRATION_2_3
import dev.benyamin.lethe.data.db.MIGRATION_3_4
import dev.benyamin.lethe.data.db.MIGRATION_4_5
import dev.benyamin.lethe.data.db.MIGRATION_5_6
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
    fun databaseIsVersionSixAndCreatesEveryTable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "migration-test.db"
        context.deleteDatabase(databaseName)

        val database = Room.databaseBuilder(
            context,
            LetheDatabase::class.java,
            databaseName,
        ).addMigrations(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
        ).build()

        try {
            runBlocking {
                database.useWriterConnection { connection ->
                    connection.usePrepared("PRAGMA user_version") { statement ->
                        assertTrue(statement.step())
                        assertEquals(6L, statement.getLong(0))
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
                                "download_items",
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

    @Test
    fun migrationFromTwoToThreeKeepsPlayEventsAndAddsStatsIndices() = runBlocking {
        InstrumentationRegistry.getInstrumentation().targetContext
            .deleteDatabase("migration-helper.db")
        val versionTwo = helper.createDatabase(2)
        versionTwo.execSQL(
            """
            INSERT INTO play_events (
                id, trackId, deviceId, playedAtUtc, offsetMinutes, durationMs,
                listenedMs, completed, skipped, titleSnapshot, artistSnapshot,
                albumSnapshot, genreSnapshot, artworkHashSnapshot, createdAt, synced
            ) VALUES (
                'event', 'track', 'device', 1000, 0, 180000, 90000, 0, 0,
                'Old Song', 'Artist', 'Album', 'Rock', NULL, 1000, 0
            )
            """.trimIndent(),
        )

        val migrated = helper.runMigrationsAndValidate(3, listOf(MIGRATION_2_3))

        assertEquals(1L, migrated.queryLong("SELECT COUNT(*) FROM play_events"))
        assertEquals(
            "Old Song",
            migrated.queryString("SELECT titleSnapshot FROM play_events WHERE id = 'event'"),
        )
        assertEquals(
            1L,
            migrated.queryLong(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' " +
                    "AND name = 'index_play_events_playedAtUtc_trackId'",
            ),
        )
        assertEquals(
            1L,
            migrated.queryLong(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' " +
                    "AND name = 'index_play_events_trackId_playedAtUtc'",
            ),
        )
    }

    @Test
    fun migrationFromThreeToFourAddsPendingDownloadHash() = runBlocking {
        InstrumentationRegistry.getInstrumentation().targetContext
            .deleteDatabase("migration-helper.db")
        val versionThree = helper.createDatabase(3)
        versionThree.execSQL(
            """
            INSERT INTO tracks (
                id, title, artist, album, albumArtist, year, trackNo, discNo, genre,
                composer, comment, durationMs, format, sampleRate, channels, bitRate,
                relativePath, filePath, fileSize, blobHash, artworkHash, importedAt,
                addedAt, updatedAt, lastPlayedAt, baseRevision, dirty, deletedAt
            ) VALUES (
                'track', 'Old Song', 'Artist', 'Album', 'Artist', 2026, 1, 1, 'Rock',
                NULL, NULL, 180000, 'flac', 44100, 2, 320000,
                'Root/track.flac', '/music/Root/track.flac', 1000, 'blob', NULL, 1000,
                1000, 1000, NULL, NULL, 0, NULL
            )
            """.trimIndent(),
        )

        val migrated = helper.runMigrationsAndValidate(4, listOf(MIGRATION_3_4))

        assertEquals(1L, migrated.queryLong("SELECT COUNT(*) FROM tracks"))
        assertEquals(
            "Old Song",
            migrated.queryString("SELECT title FROM tracks WHERE id = 'track'"),
        )
        assertEquals(
            1L,
            migrated.queryLong(
                "SELECT COUNT(*) FROM pragma_table_info('tracks') WHERE name = 'downloadHash'",
            ),
        )
        assertEquals(
            1L,
            migrated.queryLong("SELECT COUNT(*) FROM tracks WHERE downloadHash IS NULL"),
        )
    }

    @Test
    fun migrationFromFourToFiveAddsFavouriteDefaultingToFalse() = runBlocking {
        InstrumentationRegistry.getInstrumentation().targetContext
            .deleteDatabase("migration-helper.db")
        val versionFour = helper.createDatabase(4)
        versionFour.execSQL(
            """
            INSERT INTO tracks (
                id, title, artist, album, albumArtist, year, trackNo, discNo, genre,
                composer, comment, durationMs, format, sampleRate, channels, bitRate,
                relativePath, filePath, fileSize, blobHash, artworkHash, importedAt,
                addedAt, updatedAt, lastPlayedAt, baseRevision, dirty, deletedAt,
                downloadHash
            ) VALUES (
                'track', 'Old Song', 'Artist', 'Album', 'Artist', 2026, 1, 1, 'Rock',
                NULL, NULL, 180000, 'flac', 44100, 2, 320000,
                'Root/track.flac', '/music/Root/track.flac', 1000, 'blob', NULL, 1000,
                1000, 1000, NULL, NULL, 0, NULL, NULL
            )
            """.trimIndent(),
        )

        val migrated = helper.runMigrationsAndValidate(5, listOf(MIGRATION_4_5))

        assertEquals(1L, migrated.queryLong("SELECT COUNT(*) FROM tracks"))
        assertEquals(
            "Old Song",
            migrated.queryString("SELECT title FROM tracks WHERE id = 'track'"),
        )
        assertEquals(
            1L,
            migrated.queryLong(
                "SELECT COUNT(*) FROM pragma_table_info('tracks') WHERE name = 'favourite'",
            ),
        )
        assertEquals(
            1L,
            migrated.queryLong("SELECT COUNT(*) FROM tracks WHERE favourite = 0"),
        )
    }

    @Test
    fun migrationFromFiveToSixAddsYoutubeIdAndDownloadQueue() = runBlocking {
        InstrumentationRegistry.getInstrumentation().targetContext
            .deleteDatabase("migration-helper.db")
        val versionFive = helper.createDatabase(5)
        versionFive.execSQL(
            """
            INSERT INTO tracks (
                id, title, artist, album, albumArtist, year, trackNo, discNo, genre,
                composer, comment, durationMs, format, sampleRate, channels, bitRate,
                relativePath, filePath, fileSize, blobHash, artworkHash, importedAt,
                addedAt, updatedAt, lastPlayedAt, baseRevision, dirty, deletedAt,
                downloadHash, favourite
            ) VALUES (
                'track', 'Old Song', 'Artist', 'Album', 'Artist', 2026, 1, 1, 'Rock',
                NULL, NULL, 180000, 'flac', 44100, 2, 320000,
                'Root/track.flac', '/music/Root/track.flac', 1000, 'blob', NULL, 1000,
                1000, 1000, NULL, NULL, 0, NULL, NULL, 0
            )
            """.trimIndent(),
        )
        versionFive.execSQL(
            """
            INSERT INTO playlists (id, name, description, createdAt, updatedAt, baseRevision, dirty, deletedAt)
            VALUES ('playlist', 'Road Trip', NULL, 1000, 1000, NULL, 1, NULL)
            """.trimIndent(),
        )
        versionFive.execSQL(
            """
            INSERT INTO play_events (
                id, trackId, deviceId, playedAtUtc, offsetMinutes, durationMs,
                listenedMs, completed, skipped, titleSnapshot, artistSnapshot,
                albumSnapshot, genreSnapshot, artworkHashSnapshot, createdAt, synced
            ) VALUES (
                'event', 'track', 'device', 1000, 0, 180000, 90000, 0, 0,
                'Old Song', 'Artist', 'Album', 'Rock', NULL, 1000, 0
            )
            """.trimIndent(),
        )

        val migrated = helper.runMigrationsAndValidate(6, listOf(MIGRATION_5_6))

        assertEquals(1L, migrated.queryLong("SELECT COUNT(*) FROM tracks"))
        assertEquals(1L, migrated.queryLong("SELECT COUNT(*) FROM playlists"))
        assertEquals(1L, migrated.queryLong("SELECT COUNT(*) FROM play_events"))
        assertEquals(
            1L,
            migrated.queryLong("SELECT COUNT(*) FROM tracks WHERE youtubeId IS NULL"),
        )
        assertEquals(
            1L,
            migrated.queryLong(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' " +
                    "AND name = 'download_items'",
            ),
        )
        listOf(
            "index_tracks_youtubeId",
            "index_download_items_status",
            "index_download_items_completedAt",
            "index_download_items_youtubeId",
            "index_download_items_batchId",
        ).forEach { index ->
            assertEquals(
                1L,
                migrated.queryLong(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = '$index'",
                ),
            )
        }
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
