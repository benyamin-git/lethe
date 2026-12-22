package dev.benyamin.lethe.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.DeleteManager
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.MoveManager
import dev.benyamin.lethe.data.playlist.PlaylistRepository
import dev.benyamin.lethe.data.tags.TagRepository
import dev.benyamin.lethe.ui.tags.BulkEditUiState
import dev.benyamin.lethe.ui.tags.BulkEditViewModel
import dev.benyamin.lethe.work.TagWriteScheduler
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlaylistFlowTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var tagRepository: TagRepository

    @Inject
    lateinit var deleteManager: DeleteManager

    @Inject
    lateinit var moveManager: MoveManager

    @Inject
    lateinit var libraryRepository: LibraryRepository

    @Inject
    lateinit var playlistRepository: PlaylistRepository

    @Inject
    lateinit var tagWriteScheduler: TagWriteScheduler

    private lateinit var viewModel: BulkEditViewModel

    @Before
    fun setUp() {
        hiltRule.inject()
        viewModel = BulkEditViewModel(
            tagRepository = tagRepository,
            playlistRepository = playlistRepository,
            deleteManager = deleteManager,
            moveManager = moveManager,
            libraryRepository = libraryRepository,
            tagWriteScheduler = tagWriteScheduler,
            trackDao = database.trackDao(),
        )
    }

    @After
    fun tearDown() = runBlocking {
        database.trackDao().deleteTracks(SEEDED_IDS)
    }

    @Test
    fun creatingAPlaylistFromSelectionAddsBothSongsInOrder() = runBlocking {
        database.trackDao().upsertAll(
            listOf(track("flow-a", "First Light"), track("flow-b", "Second Wind")),
        )
        viewModel.enterSelection("flow-b")
        viewModel.toggle("flow-a")
        assertEquals(
            listOf("flow-b", "flow-a"),
            viewModel.state.value.selection.selectedIds.toList(),
        )

        viewModel.openPlaylistPicker()
        assertTrue(viewModel.state.value.playlistPicker)
        viewModel.startCreatingPlaylist()
        assertTrue(viewModel.state.value.creatingPlaylist)

        val name = "Flow Mix ${System.nanoTime()}"
        viewModel.createPlaylistFromSelection(name, "From selection")
        awaitState { state -> state.selection.count == 0 && !state.creatingPlaylist }

        val playlist = playlistRepository.observeAll().first()
            .first { summary -> summary.name == name }
        val detail = playlistRepository.observe(playlist.id).first()
        assertEquals(
            listOf("flow-b", "flow-a"),
            detail?.items?.map { item -> item.track.id },
        )
        playlistRepository.delete(playlist.id)
    }

    @Test
    fun duplicateSelectionWarnsThenAddsASecondCopy() = runBlocking {
        database.trackDao().upsertAll(listOf(track("flow-a", "First Light")))
        val playlistId = playlistRepository.create("Flow Duplicates ${System.nanoTime()}", "")
        playlistRepository.addTracks(playlistId, listOf("flow-a"))

        viewModel.enterSelection("flow-a")
        viewModel.openPlaylistPicker()
        viewModel.addSelectionToPlaylist(playlistId)

        val warned = awaitState { state -> state.duplicatePrompt != null }
        assertEquals(1, warned.duplicatePrompt?.duplicateCount)
        assertEquals(
            listOf("flow-a"),
            playlistRepository.observe(playlistId).first()?.items?.map { item -> item.track.id },
        )

        viewModel.confirmDuplicates()
        awaitState { state -> state.selection.count == 0 && state.duplicatePrompt == null }
        assertEquals(
            listOf("flow-a", "flow-a"),
            playlistRepository.observe(playlistId).first()?.items?.map { item -> item.track.id },
        )
        playlistRepository.delete(playlistId)
    }

    @Test
    fun cancellingTheWarningKeepsTheSelectionAndAddsNothing() = runBlocking {
        database.trackDao().upsertAll(listOf(track("flow-a", "First Light")))
        val playlistId = playlistRepository.create("Flow Cancel ${System.nanoTime()}", "")
        playlistRepository.addTracks(playlistId, listOf("flow-a"))

        viewModel.enterSelection("flow-a")
        viewModel.openPlaylistPicker()
        viewModel.addSelectionToPlaylist(playlistId)
        awaitState { state -> state.duplicatePrompt != null }

        viewModel.cancelDuplicates()

        assertEquals(1, viewModel.state.value.selection.count)
        assertEquals(
            listOf("flow-a"),
            playlistRepository.observe(playlistId).first()?.items?.map { item -> item.track.id },
        )
        playlistRepository.delete(playlistId)
    }

    private suspend fun awaitState(
        predicate: (BulkEditUiState) -> Boolean,
    ): BulkEditUiState = withTimeout(5_000) {
        viewModel.state.first(predicate)
    }

    private fun track(id: String, title: String) = TrackEntity(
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
        relativePath = "Flow/$id.flac",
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

    private companion object {
        val SEEDED_IDS = listOf("flow-a", "flow-b")
    }
}
