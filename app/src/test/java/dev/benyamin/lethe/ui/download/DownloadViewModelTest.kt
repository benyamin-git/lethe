package dev.benyamin.lethe.ui.download

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.benyamin.lethe.data.FakeDownloadDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.download.DownloadActiveJobs
import dev.benyamin.lethe.data.download.DownloadErrorKind
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.DownloadItemStatus
import dev.benyamin.lethe.data.download.DownloadManager
import dev.benyamin.lethe.data.download.DownloadOptions
import dev.benyamin.lethe.data.download.DownloadPreview
import dev.benyamin.lethe.data.download.DownloadRepository
import dev.benyamin.lethe.data.download.PreviewEngine
import dev.benyamin.lethe.data.download.PreviewEntry
import dev.benyamin.lethe.data.download.PreviewKind
import dev.benyamin.lethe.data.download.PreviewResult
import dev.benyamin.lethe.data.download.downloadItemEntity
import dev.benyamin.lethe.data.settings.SettingsRepository
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.work.DownloadScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DownloadViewModelTest {

    private lateinit var previewEngine: FakePreviewEngine
    private lateinit var scheduler: FakeDownloadScheduler
    private lateinit var store: TestPreferencesDataStore
    private lateinit var settings: SettingsRepository
    private lateinit var downloadDao: FakeDownloadDao
    private lateinit var repository: DownloadRepository
    private lateinit var manager: DownloadManager
    private lateinit var trackDao: FakeTrackDao
    private lateinit var viewModel: DownloadViewModel

    private var now = 1_000L
    private val clock = Clock { now }
    private val playlistUrl = "https://www.youtube.com/playlist?list=PLtest"

    @Before
    fun setUp() {
        previewEngine = FakePreviewEngine()
        scheduler = FakeDownloadScheduler()
        store = TestPreferencesDataStore()
        settings = SettingsRepository(store)
        downloadDao = FakeDownloadDao()
        repository = DownloadRepository(downloadDao, clock)
        manager = DownloadManager(repository, DownloadActiveJobs(), scheduler, clock)
        trackDao = FakeTrackDao()
        viewModel = DownloadViewModel(previewEngine, manager, settings, repository, trackDao)
    }

    @Test
    fun fetchMarksInLibraryRowsAndSelectsTheRest() = runBlocking {
        withTimeout(5_000) {
            trackDao.upsert(
                trackEntity(id = "existing", filePath = "/music/existing.mp3")
                    .copy(youtubeId = "bbbbbbbbbbb"),
            )
            previewEngine.result = PreviewResult.Success(
                preview(
                    entry("aaaaaaaaaaa", "One", 1_000L, 1),
                    entry("bbbbbbbbbbb", "Two", 2_000L, 2),
                    entry("ccccccccccc", "Three", 3_000L, 3),
                ),
            )

            viewModel.actions.setLink(playlistUrl)
            viewModel.actions.fetch()
            val state = viewModel.state.first { it.fetch is DownloadFetchUi.Preview }

            assertEquals(listOf(playlistUrl), previewEngine.urls)
            val preview = (state.fetch as DownloadFetchUi.Preview).preview
            assertEquals(PreviewKind.Playlist, preview.kind)
            assertEquals("Mix", preview.title)
            assertEquals("Owner", preview.channel)
            assertEquals(6_000L, preview.totalDurationMs)
            assertEquals(3, preview.entries.size)
            assertFalse(preview.expanded)
            assertFalse(state.optionsExpanded)
            assertEquals(2, preview.selectedCount)
            assertEquals(1, preview.inLibraryCount)
            assertTrue(preview.entries[0].selected)
            assertFalse(preview.entries[1].selected)
            assertTrue(preview.entries[1].inLibrary)
            assertTrue(preview.entries[2].selected)
            assertEquals(DownloadOptions(), state.options)
        }
    }

    @Test
    fun invalidLinkShowsErrorWithoutCallingEngineAndClearResets() = runBlocking {
        withTimeout(5_000) {
            viewModel.actions.setLink("not a YouTube link")
            viewModel.actions.fetch()
            val errorState = viewModel.state.first { it.fetch is DownloadFetchUi.Error }

            assertEquals(
                DownloadErrorKind.InvalidLink,
                (errorState.fetch as DownloadFetchUi.Error).error,
            )
            assertEquals("not a YouTube link", errorState.link)
            assertTrue(previewEngine.urls.isEmpty())

            viewModel.actions.clearLink()
            val cleared = viewModel.state.first {
                it.link.isEmpty() && it.fetch is DownloadFetchUi.Idle
            }
            assertEquals("", cleared.link)
        }
    }

    @Test
    fun allInLibraryPlaylistShowsAllInLibraryError() = runBlocking {
        withTimeout(5_000) {
            trackDao.upsert(
                trackEntity(id = "a", filePath = "/music/a.mp3").copy(youtubeId = "aaaaaaaaaaa"),
            )
            trackDao.upsert(
                trackEntity(id = "b", filePath = "/music/b.mp3").copy(youtubeId = "bbbbbbbbbbb"),
            )
            previewEngine.result = PreviewResult.Success(
                preview(
                    entry("aaaaaaaaaaa", "One", 1_000L, 1),
                    entry("bbbbbbbbbbb", "Two", 2_000L, 2),
                ),
            )

            viewModel.actions.setLink(playlistUrl)
            viewModel.actions.fetch()
            val state = viewModel.state.first { it.fetch is DownloadFetchUi.Error }

            assertEquals(
                DownloadErrorKind.AllInLibrary,
                (state.fetch as DownloadFetchUi.Error).error,
            )
            assertEquals(1, previewEngine.urls.size)
        }
    }

    @Test
    fun selectionOptionsAndStartDownloadSnapshotAndClearPreview() = runBlocking {
        withTimeout(5_000) {
            previewEngine.result = PreviewResult.Success(
                preview(
                    entry("aaaaaaaaaaa", "One", 1_000L, 1),
                    entry("bbbbbbbbbbb", "Two", 2_000L, 2),
                ),
            )
            viewModel.actions.setLink(playlistUrl)
            viewModel.actions.fetch()
            viewModel.state.first { it.fetch is DownloadFetchUi.Preview }

            viewModel.actions.toggleOptions()
            viewModel.state.first { it.optionsExpanded }
            viewModel.actions.setFormat(DownloadFormat.Opus)
            viewModel.state.first { it.options.format == DownloadFormat.Opus }
            viewModel.actions.setEmbedTags(false)
            viewModel.state.first { !it.options.embedTags }
            viewModel.actions.toggleEntry("aaaaaaaaaaa")
            viewModel.state.first { previewSelected(it) == 1 }

            viewModel.actions.startDownload()
            val after = viewModel.state.first {
                it.link.isEmpty() && it.fetch is DownloadFetchUi.Idle && downloadDao.items.isNotEmpty()
            }

            assertEquals(1, downloadDao.items.size)
            val item = downloadDao.items.values.single()
            assertEquals("bbbbbbbbbbb", item.youtubeId)
            assertEquals("Opus", DownloadFormat.fromWire(item.format)?.name)
            assertFalse(item.embedTags)
            assertEquals(1, item.batchTotal)
            assertEquals(playlistUrl, item.sourceUrl)
            assertEquals(1, scheduler.enqueues)
            assertNull((after.fetch as? DownloadFetchUi.Preview))
            assertEquals(DownloadOptions(format = DownloadFormat.Opus, embedTags = false), after.options)
        }
    }

    @Test
    fun toggleSelectAllAlternatesBetweenAllAndNone() = runBlocking {
        withTimeout(5_000) {
            previewEngine.result = PreviewResult.Success(
                preview(
                    entry("aaaaaaaaaaa", "One", 1_000L, 1),
                    entry("bbbbbbbbbbb", "Two", 2_000L, 2),
                ),
            )
            viewModel.actions.setLink(playlistUrl)
            viewModel.actions.fetch()
            viewModel.state.first { it.fetch is DownloadFetchUi.Preview }

            viewModel.actions.toggleSelectAll()
            viewModel.state.first { previewSelected(it) == 0 }
            assertTrue(
                (viewModel.state.value.fetch as DownloadFetchUi.Preview)
                    .preview.entries.none { it.selected },
            )

            viewModel.actions.toggleSelectAll()
            viewModel.state.first { previewSelected(it) == 2 }
            assertTrue(
                (viewModel.state.value.fetch as DownloadFetchUi.Preview)
                    .preview.entries.all { it.selected },
            )
        }
    }

    @Test
    fun activeAndCompletionSummariesAndClearRecent() = runBlocking {
        withTimeout(5_000) {
            val completed = downloadItemEntity(
                id = "item-1",
                status = DownloadItemStatus.Completed,
                batchId = "batch-1",
                batchTotal = 3,
                title = "Done",
                artist = "Artist",
                playlistTitle = "Mix",
                embedTags = true,
                progress = 100,
                trackId = "track-1",
                artworkHash = "art-1",
                completedAt = 10L,
            )
            val downloading = downloadItemEntity(
                id = "item-2",
                status = DownloadItemStatus.Downloading,
                batchId = "batch-1",
                batchTotal = 3,
                title = "Live",
                artist = "Artist",
                playlistTitle = "Mix",
                embedTags = true,
                progress = 50,
                etaSeconds = 30L,
                createdAt = 2L,
            )
            val queued = downloadItemEntity(
                id = "item-3",
                status = DownloadItemStatus.Queued,
                batchId = "batch-1",
                batchTotal = 3,
                title = "Queued",
                artist = "Artist",
                playlistTitle = "Mix",
                embedTags = true,
                progress = 0,
                createdAt = 3L,
            )
            repository.insertAll(listOf(completed, downloading, queued))

            val activeState = viewModel.state.first { it.activeSummary != null }
            assertEquals(
                ActiveBatchUi(
                    total = 3,
                    done = 1,
                    queued = 1,
                    progress = 50,
                    etaSeconds = 30L,
                ),
                activeState.activeSummary,
            )
            assertEquals(listOf("item-2", "item-3"), activeState.active.map { it.id })
            assertNull(activeState.completionSummary)
            assertEquals(listOf("item-1"), activeState.recent.map { it.id })

            downloadDao.upsert(
                downloading.copy(
                    status = DownloadItemStatus.Completed.wireName,
                    progress = 100,
                    completedAt = 20L,
                    trackId = "track-2",
                    artworkHash = "art-2",
                ),
            )
            downloadDao.upsert(
                queued.copy(
                    status = DownloadItemStatus.Completed.wireName,
                    progress = 100,
                    completedAt = 30L,
                    trackId = "track-3",
                    artworkHash = "art-3",
                ),
            )

            val completedState = viewModel.state.first {
                it.active.isEmpty() && it.completionSummary != null
            }
            assertNull(completedState.activeSummary)
            assertEquals(
                CompletionBatchUi(tracksAdded = 3, title = "Mix", embedTags = true),
                completedState.completionSummary,
            )
            assertEquals(3, completedState.recent.size)
            assertEquals("item-3", completedState.recent.first().id)
            assertEquals("track-3", completedState.recent.first().trackId)
            assertEquals("art-3", completedState.recent.first().artworkHash)

            viewModel.actions.clearRecent()
            val cleared = viewModel.state.first {
                it.recent.isEmpty() && it.completionSummary == null
            }
            assertTrue(cleared.recent.isEmpty())
            assertTrue(downloadDao.items.isEmpty())
        }
    }

    @Test
    fun oldFailedBatchDoesNotOwnActiveSummary() = runBlocking {
        withTimeout(5_000) {
            repository.insertAll(
                listOf(
                    downloadItemEntity(
                        id = "old-failed",
                        status = DownloadItemStatus.Failed,
                        batchId = "old-batch",
                        batchTotal = 8,
                        errorKind = DownloadErrorKind.Offline.wireName,
                        createdAt = 1L,
                    ),
                    downloadItemEntity(
                        id = "new-active",
                        status = DownloadItemStatus.Downloading,
                        batchId = "new-batch",
                        batchTotal = 2,
                        progress = 50,
                        createdAt = 10L,
                    ),
                    downloadItemEntity(
                        id = "new-queued",
                        status = DownloadItemStatus.Queued,
                        batchId = "new-batch",
                        batchTotal = 2,
                        createdAt = 11L,
                    ),
                ),
            )

            val state = viewModel.state.first { it.activeSummary != null }

            assertEquals(
                ActiveBatchUi(
                    total = 2,
                    done = 0,
                    queued = 1,
                    progress = 25,
                    etaSeconds = null,
                ),
                state.activeSummary,
            )
            assertEquals(
                listOf("old-failed", "new-active", "new-queued"),
                state.active.map { it.id },
            )
        }
    }

    @Test
    fun batchLargerThanRecentPruneKeepsFullCompletionSummary() = runBlocking {
        withTimeout(5_000) {
            val count = 25
            repository.insertAll(
                (1..count).map { index ->
                    downloadItemEntity(
                        id = "item-$index",
                        status = DownloadItemStatus.Queued,
                        batchId = "big-batch",
                        batchTotal = count,
                        playlistTitle = "Mix",
                        embedTags = true,
                        createdAt = index.toLong(),
                    )
                },
            )
            repeat(count) { index ->
                now = 2_000L + index
                val claimed = repository.claimNextQueued()!!
                repository.markCompleted(
                    claimed.id,
                    trackId = "track-${claimed.id}",
                    blobHash = "hash-${claimed.id}",
                    artworkHash = null,
                )
            }

            val state = viewModel.state.first {
                it.active.isEmpty() && it.completionSummary != null
            }

            assertEquals(
                CompletionBatchUi(tracksAdded = 25, title = "Mix", embedTags = true),
                state.completionSummary,
            )
            assertEquals(20, state.recent.size)
            assertEquals("item-25", state.recent.first().id)
        }
    }

    @Test
    fun retryCancelItemAndCancelAllUseTheQueueManager() = runBlocking {
        withTimeout(5_000) {
            repository.insertAll(
                listOf(
                    downloadItemEntity(
                        id = "failed",
                        status = DownloadItemStatus.Failed,
                        errorKind = DownloadErrorKind.Offline.wireName,
                        createdAt = 1L,
                    ),
                    downloadItemEntity(
                        id = "queued",
                        status = DownloadItemStatus.Queued,
                        createdAt = 2L,
                    ),
                ),
            )
            viewModel.state.first { it.active.size == 2 }

            viewModel.actions.retryItem("failed")
            viewModel.state.first { state ->
                state.active.firstOrNull { it.id == "failed" }?.status == DownloadItemStatus.Queued
            }
            assertEquals(
                DownloadItemStatus.Queued.wireName,
                downloadDao.items.getValue("failed").status,
            )
            assertEquals(1, scheduler.enqueues)

            viewModel.actions.cancelItem("queued")
            viewModel.state.first { state -> state.active.none { it.id == "queued" } }
            assertNull(downloadDao.items["queued"])

            viewModel.actions.cancelAll()
            viewModel.state.first { it.active.isEmpty() }
            assertEquals(1, scheduler.cancels)
            assertTrue(downloadDao.items.isEmpty())
        }
    }

    private fun preview(vararg entries: PreviewEntry) = DownloadPreview(
        kind = PreviewKind.Playlist,
        id = "PLtest",
        title = "Mix",
        channel = "Owner",
        durationMs = entries.sumOf { it.durationMs },
        thumbnailUrl = null,
        entries = entries.toList(),
        skippedUnavailable = 0,
    )

    private fun entry(
        youtubeId: String,
        title: String,
        durationMs: Long,
        playlistIndex: Int,
    ) = PreviewEntry(
        youtubeId = youtubeId,
        title = title,
        artist = "Owner",
        durationMs = durationMs,
        playlistIndex = playlistIndex,
    )

    private fun previewSelected(state: DownloadUiState): Int =
        (state.fetch as? DownloadFetchUi.Preview)?.preview?.selectedCount ?: -1

    private class FakePreviewEngine : PreviewEngine {
        var result: PreviewResult = PreviewResult.Failure(DownloadErrorKind.Extraction)
        val urls = mutableListOf<String>()

        override suspend fun fetch(url: String): PreviewResult {
            urls += url
            return result
        }
    }

    private class FakeDownloadScheduler : DownloadScheduler {
        var enqueues = 0
        var cancels = 0

        override fun enqueue() {
            enqueues++
        }

        override fun cancel() {
            cancels++
        }
    }

    private class TestPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())

        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }
}
