package dev.benyamin.lethe.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.MergeManager
import dev.benyamin.lethe.data.search.SearchRepository
import dev.benyamin.lethe.data.sync.MutationPusher
import dev.benyamin.lethe.data.sync.MutationResult
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.PushOutcome
import dev.benyamin.lethe.ui.library.MergeActions
import dev.benyamin.lethe.ui.library.MergeSheet
import dev.benyamin.lethe.ui.library.MergeViewModel
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MergeTest {

    @get:Rule
    val compose = createComposeRule()

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private lateinit var database: LetheDatabase
    private lateinit var viewModel: MergeViewModel

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            LetheDatabase::class.java,
        ).allowMainThreadQueries().build()

        val pusher = MutationPusher { mutations ->
            PushOutcome.Response(
                mutations.map { mutation ->
                    MutationResult(
                        mutationId = mutation.mutationId,
                        status = MutationStatus.Applied,
                        revision = 9L,
                    )
                },
            )
        }
        val manager = MergeManager(
            trackDao = database.trackDao(),
            playlistDao = database.playlistDao(),
            playEventDao = database.playEventDao(),
            blobTrashDao = database.blobTrashDao(),
            pusher = pusher,
            json = json,
            clock = Clock { NOW },
        )
        viewModel = MergeViewModel(
            trackDao = database.trackDao(),
            searchRepository = SearchRepository(
                trackFtsDao = database.trackFtsDao(),
                playlistDao = database.playlistDao(),
            ),
            mergeManager = manager,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun mergingFromTheSheetLeavesOneTrackAndKeepsHistoryAndPlaylists() = runBlocking {
        seedLibrary()
        compose.setContent { MergeHost(viewModel) }

        compose.waitForTag("merge-sheet")
        compose.waitForTag("merge-search")
        // SetText is deterministic on TV emulators where the IME can drop a
        // commit typed while the sheet is still sliding in.
        compose.onNodeWithTag("merge-search").performTextReplacement("Glass")
        // The result row may sit below the sheet viewport while the TV IME is
        // open, so wait on the view state before scrolling to it.
        compose.waitUntil(10_000) {
            viewModel.state.value.results.any { track -> track.id == LOSER_ID }
        }
        compose.scrollSheetTo("merge-result-$LOSER_ID")
        compose.onNodeWithTag("merge-result-$LOSER_ID").performClick()

        compose.waitForTag("merge-metadata-loser")
        compose.onNodeWithTag("merge-metadata-loser").performClick()
        compose.scrollSheetTo("merge-audio-loser")
        compose.onNodeWithTag("merge-audio-loser").performClick()
        compose.scrollSheetTo("merge-confirm")
        compose.onNodeWithTag("merge-confirm").performClick()
        compose.waitForTag("merge-confirm-dialog")
        compose.onNodeWithTag("merge-confirm-dialog").performClick()

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("merge-sheet").fetchSemanticsNodes().isEmpty()
        }

        val survivor = database.trackDao().getAnyById(SURVIVOR_ID)
        assertNotNull(survivor)
        assertEquals("Glass Harbor (Live)", survivor!!.title)
        assertEquals("loser-blob", survivor.blobHash)
        assertEquals(9L, survivor.baseRevision)
        assertEquals(1, database.trackDao().observeCount().first())
        assertNotNull(database.trackDao().getAnyById(LOSER_ID)?.deletedAt)

        val items = database.playlistDao().getItems(PLAYLIST_ID)
        assertEquals(2, items.size)
        assertEquals(listOf(SURVIVOR_ID, SURVIVOR_ID), items.map { item -> item.trackId })

        assertEquals(1, database.playEventDao().observeCount().first())
        val history = database.playEventDao().observeForTrack(SURVIVOR_ID).first()
        assertEquals(1, history.size)
        assertEquals("Glass Harbor (Live)", history.single().titleSnapshot)
    }

    @Composable
    private fun MergeHost(viewModel: MergeViewModel) {
        val state by viewModel.state.collectAsState()
        LaunchedEffect(Unit) {
            viewModel.start(SURVIVOR_ID)
        }
        LetheTheme {
            if (state.open) {
                MergeSheet(
                    state = state,
                    actions = MergeActions(
                        dismiss = viewModel::dismiss,
                        setQuery = viewModel::setQuery,
                        choose = viewModel::choose,
                        setMetadataSide = viewModel::setMetadataSide,
                        setAudioSide = viewModel::setAudioSide,
                        backToPicker = viewModel::backToPicker,
                        requestConfirm = viewModel::requestConfirm,
                        cancelConfirm = viewModel::cancelConfirm,
                        confirm = viewModel::confirm,
                    ),
                )
            }
        }
    }

    private suspend fun seedLibrary() {
        database.trackDao().upsert(
            trackEntity(
                id = SURVIVOR_ID,
                title = "Glass Harbor",
                filePath = "/music/survivor.flac",
                blobHash = "survivor-blob",
                baseRevision = 1L,
            ),
        )
        database.trackDao().upsert(
            trackEntity(
                id = LOSER_ID,
                title = "Glass Harbor (Live)",
                filePath = "/music/loser.flac",
                blobHash = "loser-blob",
                baseRevision = 2L,
            ),
        )
        database.playlistDao().upsert(
            PlaylistEntity(
                id = PLAYLIST_ID,
                name = "Night Drive",
                description = null,
                createdAt = NOW,
                updatedAt = NOW,
                baseRevision = 2L,
                dirty = false,
                deletedAt = null,
            ),
        )
        database.playlistDao().upsertItems(
            listOf(
                PlaylistItemEntity(
                    id = "item-survivor",
                    playlistId = PLAYLIST_ID,
                    trackId = SURVIVOR_ID,
                    position = 1.0,
                    addedAt = NOW,
                ),
                PlaylistItemEntity(
                    id = "item-loser",
                    playlistId = PLAYLIST_ID,
                    trackId = LOSER_ID,
                    position = 2.0,
                    addedAt = NOW,
                ),
            ),
        )
        database.playEventDao().insert(
            PlayEventEntity(
                id = "event-1",
                trackId = LOSER_ID,
                deviceId = "device-1",
                playedAtUtc = NOW,
                offsetMinutes = 0,
                durationMs = 180_000L,
                listenedMs = 180_000L,
                completed = true,
                skipped = false,
                titleSnapshot = "Glass Harbor (Live)",
                artistSnapshot = "Aria Dial",
                albumSnapshot = "Glass Harbor",
                genreSnapshot = null,
                artworkHashSnapshot = null,
                createdAt = NOW,
                synced = true,
            ),
        )
    }

    private fun trackEntity(
        id: String,
        title: String,
        filePath: String,
        blobHash: String,
        baseRevision: Long,
    ) = TrackEntity(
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
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 320_000,
        relativePath = "Root/$id.flac",
        filePath = filePath,
        fileSize = 1_000L,
        blobHash = blobHash,
        artworkHash = null,
        importedAt = NOW,
        addedAt = NOW,
        updatedAt = NOW,
        lastPlayedAt = null,
        baseRevision = baseRevision,
        dirty = false,
        deletedAt = null,
    )

    private fun ComposeTestRule.waitForTag(tag: String) {
        waitUntil(10_000) {
            onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun ComposeTestRule.scrollSheetTo(tag: String) {
        onNodeWithTag("merge-list").performScrollToNode(hasTestTag(tag))
    }

    private companion object {
        const val NOW = 5_000L
        const val SURVIVOR_ID = "survivor"
        const val LOSER_ID = "loser"
        const val PLAYLIST_ID = "playlist-1"
    }
}
