package dev.benyamin.lethe.db

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.data.db.LetheDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @Test
    fun databaseIsVersionOneAndCreatesEveryTable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "migration-test.db"
        context.deleteDatabase(databaseName)

        val database = Room.databaseBuilder(
            context,
            LetheDatabase::class.java,
            databaseName,
        ).build()

        try {
            runBlocking {
                database.useWriterConnection { connection ->
                    connection.usePrepared("PRAGMA user_version") { statement ->
                        assertTrue(statement.step())
                        assertEquals(1L, statement.getLong(0))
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
}
