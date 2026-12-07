package dev.benyamin.lethe.ui

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.graphics.toArgb
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.HiltTestActivity
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.recap.RecapImageRenderer
import dev.benyamin.lethe.data.recap.RecapPage
import dev.benyamin.lethe.ui.recap.RecapShare
import dev.benyamin.lethe.ui.theme.ThemeMode
import dev.benyamin.lethe.ui.theme.lightColors
import dev.benyamin.lethe.ui.theme.oledColors
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class RecapTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var renderer: RecapImageRenderer

    @Inject
    @ApplicationContext
    lateinit var context: android.content.Context

    private val currentYear = LocalDate.now().year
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
        java.io.File(context.cacheDir, "recap").deleteRecursively()
        Unit
    }

    @Test
    fun swipesFivePagesAndRendersAShareablePng() {
        val track = track(id = "recap-track")
        seededTrackIds += track.id
        runBlocking {
            database.trackDao().upsert(track)
            val today = LocalDate.now()
            repeat(5) { index ->
                insertEvent(
                    id = "recap-event-$index",
                    trackId = track.id,
                    date = today.minusDays((4 - index).toLong()),
                    listenedMs = 120_000L,
                )
            }
        }

        compose.setContent { LetheRoot() }
        compose.onNodeWithTag("nav-stats").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("stats-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("stats-content").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("stats-content").performScrollToNode(hasTestTag("stats-open-recap"))
        compose.onNodeWithTag("stats-open-recap").performClick()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("recap-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("recap-page-0").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("recap-page-0").assertIsDisplayed()
        compose.onNodeWithTag("recap-dot-0").assertIsDisplayed()

        for (index in 1 until 5) {
            compose.onNodeWithTag("recap-pager").performTouchInput { swipeLeft() }
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("recap-page-$index").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("recap-page-$index").assertIsDisplayed()
            compose.onNodeWithTag("recap-dot-$index").assertIsDisplayed()
        }
        compose.onNodeWithTag("recap-streak").assertIsDisplayed()
        compose.onNodeWithTag("recap-share-button").assertIsDisplayed()

        compose.onNodeWithTag("recap-close").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("stats-screen").fetchSemanticsNodes().isNotEmpty()
        }

        val page = RecapPage.StreakAndSummary(
            year = currentYear,
            longestStreakDays = 12,
            artists = 96,
            albums = 214,
            plays = 1_284,
        )
        val light = renderer.render(page, ThemeMode.Light)
        assertEquals(1080, light.width)
        assertEquals(1920, light.height)
        assertEquals(lightColors.primarySurface.toArgb(), light.getPixel(8, 8))
        assertTrue(light.getPixel(540, 960) != 0)

        val oled = renderer.render(page, ThemeMode.Oled)
        assertEquals(oledColors.primarySurface.toArgb(), oled.getPixel(8, 8))

        val file = renderer.write(page, ThemeMode.Dark)
        assertTrue(file.isFile)
        assertTrue(file.length() > 0L)
        assertEquals("recap", file.parentFile?.name)
        val magic = file.inputStream().use { stream -> ByteArray(8).also { stream.read(it) } }
        assertArrayEquals(
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
            magic,
        )

        val intent = RecapShare.intent(context, file)
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("image/png", intent.type)
        val uri = intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertNotNull(uri)
        assertNotNull(context.contentResolver.openInputStream(uri!!))
        assertTrue(
            context.contentResolver.openInputStream(uri)!!.use { stream ->
                stream.read() == 0x89
            },
        )
    }

    private suspend fun insertEvent(
        id: String,
        trackId: String,
        date: LocalDate,
        listenedMs: Long,
    ) {
        database.playEventDao().insert(
            PlayEventEntity(
                id = id,
                trackId = trackId,
                deviceId = "recap-test",
                playedAtUtc = date.atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
                offsetMinutes = 0,
                durationMs = 240_000L,
                listenedMs = listenedMs,
                completed = false,
                skipped = false,
                titleSnapshot = "Recap Song",
                artistSnapshot = "Aria Dial",
                albumSnapshot = "Glass Harbor",
                genreSnapshot = "Dream Pop",
                artworkHashSnapshot = null,
                createdAt = 0L,
                synced = false,
            ),
        )
    }

    private fun track(id: String): TrackEntity = TrackEntity(
        id = id,
        title = "Recap Song",
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = currentYear,
        trackNo = 1,
        discNo = 1,
        genre = "Dream Pop",
        composer = null,
        comment = null,
        durationMs = 240_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Recap/$id.flac",
        filePath = "/music/Recap/$id.flac",
        fileSize = 1L,
        blobHash = "blob-$id",
        artworkHash = null,
        importedAt = 1L,
        addedAt = 1L,
        updatedAt = 1L,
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
