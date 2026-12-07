package dev.benyamin.lethe.ui

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.HiltTestActivity
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.albumKey
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class StatsTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var database: LetheDatabase

    private val currentYear = LocalDate.now().year
    private val previousYear = currentYear - 1
    private val seededTrackIds = mutableListOf<String>()

    @Before
    fun setUp() = runBlocking {
        hiltRule.inject()
        clearEvents()
        seededTrackIds.clear()
    }

    @After
    fun tearDown() = runBlocking {
        clearEvents()
        if (seededTrackIds.isNotEmpty()) {
            database.trackDao().deleteTracks(seededTrackIds)
        }
    }

    @Test
    fun yearSwitchSeeAllAndEmptyState() {
        runBlocking {
            repeat(55) { index ->
                val date = LocalDate.of(previousYear, 6, 1).plusDays((index % 28).toLong())
                insertEvent(
                    id = "stats-event-$index",
                    trackId = "stats-gone-$index",
                    date = date,
                    listenedMs = 60_000L + index * 1_000L,
                    title = "Track $index",
                    artist = "Artist %02d".format(index),
                    album = "Album $index",
                    genre = "Genre ${index % 3}",
                )
            }
        }

        compose.setContent { LetheRoot() }
        compose.onNodeWithTag("nav-stats").performClick()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("stats-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("No stats for $currentYear").assertExists()

        compose.onNodeWithTag("stats-year-chip").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("stats-year-$previousYear").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("stats-year-$previousYear").performClick()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("stats-listening-time").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("stats-content").performScrollToNode(hasTestTag("stats-see-all-artists"))
        compose.onNodeWithTag("stats-see-all-artists").performClick()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("stats-see-all-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("stats-see-all-count").assertTextEquals("50 results")
        compose.onNodeWithTag("stats-sheet-row-0").assertExists()
    }

    @Test
    fun homeContinueUsesRecentAlbumsThenFallsBackToRecentlyAdded() {
        val played = track(
            id = "stats-continue-played",
            title = "Played Song",
            artist = "Played Artist",
            album = "Played Album",
            addedAt = System.currentTimeMillis() + 10_000L,
        )
        val recent = track(
            id = "stats-continue-new",
            title = "New Song",
            artist = "New Artist",
            album = "New Album",
            addedAt = System.currentTimeMillis() + 20_000L,
        )
        seededTrackIds += listOf(played.id, recent.id)
        runBlocking {
            database.trackDao().upsertAll(listOf(played, recent))
            insertEvent(
                id = "stats-continue-event",
                trackId = played.id,
                date = LocalDate.now().minusDays(1),
                listenedMs = 120_000L,
                title = played.title,
                artist = played.artist,
                album = played.album,
                skipped = false,
                synced = true,
            )
        }

        compose.setContent { LetheRoot() }

        val playedKey = albumKey(played.albumArtist, played.artist, played.album)
        val newKey = albumKey(recent.albumArtist, recent.artist, recent.album)
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("album-card-$playedKey").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("album-card-$newKey").assertDoesNotExist()

        runBlocking { clearEvents() }

        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("album-card-$newKey").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private suspend fun insertEvent(
        id: String,
        trackId: String,
        date: LocalDate,
        listenedMs: Long,
        title: String,
        artist: String,
        album: String,
        genre: String? = "Rock",
        skipped: Boolean = false,
        synced: Boolean = false,
    ) {
        database.playEventDao().insert(
            PlayEventEntity(
                id = id,
                trackId = trackId,
                deviceId = "stats-test",
                playedAtUtc = date.atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
                offsetMinutes = 0,
                durationMs = 240_000L,
                listenedMs = listenedMs,
                completed = false,
                skipped = skipped,
                titleSnapshot = title,
                artistSnapshot = artist,
                albumSnapshot = album,
                genreSnapshot = genre,
                artworkHashSnapshot = null,
                createdAt = 0L,
                synced = synced,
            ),
        )
    }

    private fun track(
        id: String,
        title: String,
        artist: String,
        album: String,
        addedAt: Long,
    ): TrackEntity = TrackEntity(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        year = currentYear,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Stats/$id.flac",
        filePath = "/music/Stats/$id.flac",
        fileSize = 1L,
        blobHash = "blob-$id",
        artworkHash = null,
        importedAt = addedAt,
        addedAt = addedAt,
        updatedAt = addedAt,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )

    private suspend fun clearEvents() {
        database.useWriterConnection { connection ->
            connection.usePrepared("DELETE FROM play_events") { statement ->
                statement.step()
            }
        }
    }
}
