package dev.benyamin.lethe.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.room3.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.data.playlist.PlaylistDetail
import dev.benyamin.lethe.data.playlist.PlaylistItemUi
import dev.benyamin.lethe.data.playlist.PlaylistRepository
import dev.benyamin.lethe.ui.components.AddToPlaylistSheet
import dev.benyamin.lethe.ui.components.DuplicateTracksDialog
import dev.benyamin.lethe.ui.playlist.PlaylistActions
import dev.benyamin.lethe.ui.playlist.PlaylistScreen
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistMembershipTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var database: LetheDatabase
    private lateinit var repository: PlaylistRepository

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        repository = PlaylistRepository(
            playlistDao = database.playlistDao(),
            trackDao = database.trackDao(),
            clock = Clock { 1_000L },
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun addToPlaylistSheetChoosesAPlaylistOrStartsANewOne() {
        var chosen: String? = null
        var newPlaylist = 0

        compose.setContent {
            LetheTheme {
                AddToPlaylistSheet(
                    playlists = listOf(
                        summary(id = "p1", name = "Late Night Drive", trackCount = 3),
                        summary(id = "p2", name = "Focus", trackCount = 0),
                    ),
                    trackCount = 2,
                    onChoose = { id -> chosen = id },
                    onNewPlaylist = { newPlaylist++ },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("Add to playlist").assertExists()
        compose.onNodeWithTag("add-to-playlist-p1").performClick()
        assertEquals("p1", chosen)

        compose.onNodeWithTag("add-to-playlist-new").performClick()
        assertEquals(1, newPlaylist)
    }

    @Test
    fun duplicateWarningOffersAddAnyway() {
        var added = false
        var cancelled = false

        compose.setContent {
            LetheTheme {
                DuplicateTracksDialog(
                    duplicateCount = 2,
                    onAddAnyway = { added = true },
                    onCancel = { cancelled = true },
                )
            }
        }

        compose.onNodeWithText("Already in this playlist").assertExists()
        compose.onNodeWithText(
            "2 selected songs are already in this playlist. Add them again?",
        ).assertExists()
        compose.onNodeWithTag("playlist-duplicate-add").performClick()

        assertTrue(added)
        assertEquals(false, cancelled)
    }

    @Test
    fun dragReportsAMoveAndRemoveReportsTheItem() {
        var detail by mutableStateOf(detail())
        val moves = mutableListOf<Pair<Int, Int>>()
        val removed = mutableListOf<String>()

        compose.setContent {
            LetheTheme {
                PlaylistScreen(
                    detail = detail,
                    actions = PlaylistActions(
                        play = {},
                        shuffle = {},
                        playSong = { _, _ -> },
                        rename = { _, _ -> },
                        delete = {},
                        move = { from, to ->
                            moves += from to to
                            val items = detail.items.toMutableList()
                            val moved = items.removeAt(from)
                            items.add(to, moved)
                            detail = detail.copy(
                                items = items.mapIndexed { index, item ->
                                    item.copy(position = index.toDouble())
                                },
                            )
                        },
                        remove = { itemId ->
                            removed += itemId
                            detail = detail.copy(
                                items = detail.items.filterNot { item -> item.itemId == itemId },
                            )
                        },
                    ),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag("playlist-more").performClick()
        compose.onNodeWithTag("playlist-reorder").performClick()

        val density = InstrumentationRegistry.getInstrumentation()
            .targetContext.resources.displayMetrics.density
        compose.onNodeWithTag("playlist-drag-song-b", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(0f, 80f * density))
            up()
        }
        compose.waitForIdle()

        assertEquals(listOf(1 to 2), moves)
        assertEquals(listOf("song-a", "song-c", "song-b"), detail.items.map { it.track.id })

        compose.onNodeWithTag("playlist-remove-song-b", useUnmergedTree = true).performClick()
        assertEquals(listOf("item-b"), removed)
        assertEquals(listOf("song-a", "song-c"), detail.items.map { it.track.id })
    }

    @Test
    fun duplicateInsertionAndReorderPersistAcrossRepositoryReopen() = runBlocking {
        database.trackDao().upsertAll(
            listOf("a", "b", "c", "d").map { id -> trackEntity(id) },
        )
        val id = repository.create("Mix", "")
        repository.addTracks(id, listOf("a", "b", "c"))

        val duplicate = repository.addTracks(id, listOf("b", "d"))
        assertEquals(0, duplicate.added)
        assertEquals(listOf("b"), duplicate.duplicates)
        assertEquals(
            listOf("a", "b", "c"),
            database.playlistDao().getItems(id).map { item -> item.trackId },
        )

        val confirmed = repository.addTracks(id, listOf("b", "d"), allowDuplicates = true)
        assertEquals(2, confirmed.added)
        assertEquals(
            listOf("a", "b", "c", "b", "d"),
            database.playlistDao().getItems(id).map { item -> item.trackId },
        )

        repository.reorderToIndex(id, fromIndex = 0, toIndex = 4)
        val reopened = PlaylistRepository(
            playlistDao = database.playlistDao(),
            trackDao = database.trackDao(),
            clock = Clock { 1_000L },
        )
        val order = reopened.observe(id).first()!!.items.map { item -> item.track.id }
        assertEquals(listOf("b", "c", "b", "d", "a"), order)
    }

    private fun detail() = PlaylistDetail(
        summary = PlaylistSummary(
            id = "playlist-1",
            name = "Late Night Drive",
            description = "Slow synths",
            trackCount = 3,
            totalDurationMs = 540_000L,
            coverHashes = emptyList(),
            updatedAt = 1_000L,
        ),
        items = listOf(
            item("item-a", "song-a", "Nightfall", 0.0),
            item("item-b", "song-b", "Glass Harbor", 1.0),
            item("item-c", "song-c", "Low Tide", 2.0),
        ),
    )

    private fun item(itemId: String, trackId: String, title: String, position: Double) =
        PlaylistItemUi(
            itemId = itemId,
            position = position,
            track = track(trackId, title),
        )

    private fun track(id: String, title: String) = Track(
        id = id,
        title = title,
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = AudioFormat.Flac,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/$id.flac",
        filePath = "/music/$id.flac",
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        addedAt = 1_000L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )

    private fun summary(id: String, name: String, trackCount: Int) = PlaylistSummary(
        id = id,
        name = name,
        description = null,
        trackCount = trackCount,
        totalDurationMs = 0L,
        coverHashes = emptyList(),
        updatedAt = 1_000L,
    )

    private fun trackEntity(id: String) = TrackEntity(
        id = id,
        title = "Song $id",
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 320_000,
        relativePath = "Root/$id.flac",
        filePath = "/music/$id.flac",
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        importedAt = 1_000L,
        addedAt = 1_000L,
        updatedAt = 1_000L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )
}
