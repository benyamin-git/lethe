package dev.benyamin.lethe.ui.download

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.download.DownloadErrorKind
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.DownloadItemStatus
import dev.benyamin.lethe.data.download.DownloadManager
import dev.benyamin.lethe.data.download.DownloadOptions
import dev.benyamin.lethe.data.download.DownloadPreview
import dev.benyamin.lethe.data.download.DownloadRepository
import dev.benyamin.lethe.data.download.PreviewEngine
import dev.benyamin.lethe.data.download.PreviewEntry
import dev.benyamin.lethe.data.download.PreviewResult
import dev.benyamin.lethe.data.download.YouTubeLinks
import dev.benyamin.lethe.data.settings.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private data class DownloadInput(
    val link: String = "",
    val fetch: DownloadFetchUi = DownloadFetchUi.Idle,
    val optionsExpanded: Boolean = false,
)

private data class DownloadCollections(
    val active: List<DownloadItemEntity>,
    val recent: List<DownloadItemEntity>,
    val activeBatchId: String?,
    val activeBatch: List<DownloadItemEntity>,
    val completedBatch: List<DownloadItemEntity>,
)

@HiltViewModel
class DownloadViewModel @Inject constructor(
    private val previewEngine: PreviewEngine,
    private val manager: DownloadManager,
    private val settings: SettingsRepository,
    private val repository: DownloadRepository,
    private val trackDao: TrackDao,
) : ViewModel() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val input = MutableStateFlow(DownloadInput())
    private val currentOptions: StateFlow<DownloadOptions> = settings.downloadOptions.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = DownloadOptions(),
    )
    private var fetchJob: Job? = null
    private var lastPreview: DownloadPreview? = null

    private val collections: Flow<DownloadCollections> = combine(
        repository.observeActive(),
        repository.observeRecent(RECENT_LIMIT),
    ) { active, recent -> active to recent }
        .flatMapLatest { (active, recent) ->
            val activeBatchId = active
                .firstOrNull { item -> item.status != DownloadItemStatus.Failed.wireName }
                ?.batchId
                ?: active.maxByOrNull { item -> item.createdAt }?.batchId
            val completedBatchId = if (active.isEmpty()) {
                recent.firstOrNull()?.batchId
            } else {
                null
            }
            val activeBatchFlow = activeBatchId
                ?.let { batchId -> repository.observeBatchItems(batchId) }
                ?: flowOf(emptyList())
            val completedBatchFlow = completedBatchId
                ?.let { batchId -> repository.observeBatchItems(batchId) }
                ?: flowOf(emptyList())
            combine(activeBatchFlow, completedBatchFlow) { activeBatch, completedBatch ->
                DownloadCollections(
                    active = active,
                    recent = recent,
                    activeBatchId = activeBatchId,
                    activeBatch = activeBatch,
                    completedBatch = completedBatch,
                )
            }
        }

    val state: StateFlow<DownloadUiState> = combine(
        input,
        currentOptions,
        collections,
    ) { currentInput, options, currentCollections ->
        DownloadUiState(
            link = currentInput.link,
            fetch = currentInput.fetch,
            options = options,
            optionsExpanded = currentInput.optionsExpanded,
            active = currentCollections.active.map(::toItemUi),
            activeSummary = activeSummary(currentCollections),
            completionSummary = completionSummary(currentCollections),
            recent = currentCollections.recent.map(::toRecentUi),
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DownloadUiState(),
    )

    val actions: DownloadActions = DownloadActions(
        setLink = ::setLink,
        fetch = ::fetch,
        retryFetch = ::fetch,
        clearLink = ::clearLink,
        toggleOptions = ::toggleOptions,
        setFormat = ::setFormat,
        setEmbedTags = ::setEmbedTags,
        toggleExpanded = ::toggleExpanded,
        toggleEntry = ::toggleEntry,
        toggleSelectAll = ::toggleSelectAll,
        startDownload = ::startDownload,
        cancelItem = { itemId -> scope.launch { manager.cancelItem(itemId) } },
        retryItem = { itemId -> scope.launch { manager.retry(itemId) } },
        cancelAll = { scope.launch { manager.cancelAll() } },
        clearRecent = { scope.launch { manager.clearRecent() } },
    )

    override fun onCleared() {
        scope.cancel()
    }

    private fun setLink(value: String) {
        fetchJob?.cancel()
        lastPreview = null
        input.update { current ->
            current.copy(link = value, fetch = DownloadFetchUi.Idle)
        }
    }

    private fun fetch() {
        fetchJob?.cancel()
        val raw = input.value.link
        val parsed = YouTubeLinks.parse(raw)
        if (parsed == null) {
            lastPreview = null
            input.update { current ->
                current.copy(fetch = DownloadFetchUi.Error(DownloadErrorKind.InvalidLink))
            }
            return
        }
        input.update { current -> current.copy(fetch = DownloadFetchUi.Fetching) }
        lastPreview = null
        fetchJob = scope.launch {
            val result = try {
                previewEngine.fetch(parsed.url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                PreviewResult.Failure(DownloadErrorKind.Extraction)
            }
            when (result) {
                is PreviewResult.Failure -> input.update { current ->
                    current.copy(fetch = DownloadFetchUi.Error(result.error))
                }
                is PreviewResult.Success -> applyPreview(result.preview)
            }
        }
    }

    private suspend fun applyPreview(preview: DownloadPreview) {
        val liveIds = runCatching { trackDao.getLiveYouTubeIds().toSet() }
            .getOrDefault(emptySet())
        val entries = preview.entries.map { entry ->
            val inLibrary = entry.youtubeId in liveIds
            PreviewEntryUi(
                youtubeId = entry.youtubeId,
                title = entry.title,
                artist = entry.artist,
                durationMs = entry.durationMs,
                playlistIndex = entry.playlistIndex,
                inLibrary = inLibrary,
                selected = !inLibrary,
            )
        }
        if (entries.isEmpty()) {
            lastPreview = null
            input.update { current ->
                current.copy(fetch = DownloadFetchUi.Error(DownloadErrorKind.Extraction))
            }
            return
        }
        if (entries.all { entry -> entry.inLibrary }) {
            lastPreview = null
            input.update { current ->
                current.copy(fetch = DownloadFetchUi.Error(DownloadErrorKind.AllInLibrary))
            }
            return
        }
        val totalDuration = preview.durationMs.takeIf { it > 0 }
            ?: entries.sumOf { entry -> entry.durationMs }
        val ui = PreviewUi(
            kind = preview.kind,
            title = preview.title,
            channel = preview.channel,
            thumbnailUrl = preview.thumbnailUrl,
            totalDurationMs = totalDuration,
            skippedUnavailable = preview.skippedUnavailable,
            expanded = false,
            entries = entries,
            selectedCount = entries.count { entry -> entry.selected },
            inLibraryCount = entries.count { entry -> entry.inLibrary },
        )
        lastPreview = preview
        input.update { current ->
            current.copy(fetch = DownloadFetchUi.Preview(ui))
        }
    }

    private fun clearLink() {
        fetchJob?.cancel()
        lastPreview = null
        input.update { current ->
            current.copy(link = "", fetch = DownloadFetchUi.Idle)
        }
    }

    private fun toggleOptions() {
        input.update { current ->
            current.copy(optionsExpanded = !current.optionsExpanded)
        }
    }

    private fun setFormat(format: DownloadFormat) {
        scope.launch {
            settings.setDownloadOptions(currentOptions.value.copy(format = format))
        }
    }

    private fun setEmbedTags(enabled: Boolean) {
        scope.launch {
            settings.setDownloadOptions(currentOptions.value.copy(embedTags = enabled))
        }
    }

    private fun toggleExpanded() {
        updatePreview { preview ->
            preview.copy(expanded = !preview.expanded)
        }
    }

    private fun toggleEntry(youtubeId: String) {
        updatePreview { preview ->
            val updated = preview.entries.map { entry ->
                if (entry.youtubeId == youtubeId && !entry.inLibrary) {
                    entry.copy(selected = !entry.selected)
                } else {
                    entry
                }
            }
            preview.copy(
                entries = updated,
                selectedCount = updated.count { entry -> entry.selected },
            )
        }
    }

    private fun toggleSelectAll() {
        updatePreview { preview ->
            val selectable = preview.entries.filter { entry -> !entry.inLibrary }
            if (selectable.isEmpty()) {
                return@updatePreview preview
            }
            val selectAll = selectable.any { entry -> !entry.selected }
            val updated = preview.entries.map { entry ->
                if (entry.inLibrary) {
                    entry
                } else {
                    entry.copy(selected = selectAll)
                }
            }
            preview.copy(
                entries = updated,
                selectedCount = updated.count { entry -> entry.selected },
            )
        }
    }

    private fun updatePreview(transform: (PreviewUi) -> PreviewUi) {
        input.update { current ->
            val fetch = current.fetch
            if (fetch is DownloadFetchUi.Preview) {
                current.copy(fetch = DownloadFetchUi.Preview(transform(fetch.preview)))
            } else {
                current
            }
        }
    }

    private fun startDownload() {
        val previewUi = (input.value.fetch as? DownloadFetchUi.Preview)?.preview ?: return
        val basePreview = lastPreview ?: return
        val selectedIds = previewUi.entries
            .filter { entry -> entry.selected && !entry.inLibrary }
            .map { entry -> entry.youtubeId }
            .toSet()
        if (selectedIds.isEmpty()) {
            return
        }
        val selectedEntries: List<PreviewEntry> = basePreview.entries
            .filter { entry -> entry.youtubeId in selectedIds }
        if (selectedEntries.isEmpty()) {
            return
        }
        val options = currentOptions.value
        val sourceUrl = input.value.link
        scope.launch {
            manager.enqueue(basePreview, selectedEntries, options, sourceUrl)
            fetchJob?.cancel()
            lastPreview = null
            input.update { current ->
                current.copy(link = "", fetch = DownloadFetchUi.Idle)
            }
        }
    }

    private fun toItemUi(item: DownloadItemEntity): DownloadItemUi = DownloadItemUi(
        id = item.id,
        youtubeId = item.youtubeId,
        title = item.title,
        artist = item.artist,
        status = DownloadItemStatus.fromWire(item.status) ?: DownloadItemStatus.Queued,
        progress = item.progress.coerceIn(0, 100),
        etaSeconds = item.etaSeconds,
        error = DownloadErrorKind.fromWire(item.errorKind),
    )

    private fun toRecentUi(item: DownloadItemEntity): RecentDownloadUi = RecentDownloadUi(
        id = item.id,
        trackId = item.trackId.orEmpty(),
        title = item.title,
        artist = item.artist,
        artworkHash = item.artworkHash,
        completedAt = item.completedAt ?: item.updatedAt,
    )

    private fun activeSummary(collections: DownloadCollections): ActiveBatchUi? {
        val batchId = collections.activeBatchId ?: return null
        val first = collections.activeBatch.firstOrNull()
            ?: collections.active.firstOrNull { item -> item.batchId == batchId }
            ?: return null
        val batch = collections.activeBatch.ifEmpty { listOf(first) }
        val total = first.batchTotal.takeIf { it > 0 }
            ?: batch.size.coerceAtLeast(collections.active.count { it.batchId == batchId })
        val done = batch.count { item -> item.status == DownloadItemStatus.Completed.wireName }
        val queued = batch.count { item -> item.status == DownloadItemStatus.Queued.wireName }
        val progress = if (total > 0) {
            (batch.sumOf { item -> item.progress.coerceIn(0, 100) } / total)
                .coerceIn(0, 100)
        } else {
            0
        }
        val etaSeconds = batch.mapNotNull { item -> item.etaSeconds }.maxOrNull()
        return ActiveBatchUi(
            total = total,
            done = done,
            queued = queued,
            progress = progress,
            etaSeconds = etaSeconds,
        )
    }

    private fun completionSummary(collections: DownloadCollections): CompletionBatchUi? {
        if (collections.active.isNotEmpty() || collections.recent.isEmpty()) {
            return null
        }
        val firstRecent = collections.recent.first()
        val batch = collections.completedBatch.ifEmpty {
            collections.recent.filter { item -> item.batchId == firstRecent.batchId }
        }
        val first = batch.firstOrNull() ?: firstRecent
        val tracksAdded = batch.count { item ->
            item.status == DownloadItemStatus.Completed.wireName
        }.takeIf { count -> count > 0 }
            ?: collections.recent.count { item -> item.batchId == first.batchId }
        val title = first.playlistTitle?.takeIf { it.isNotBlank() } ?: first.channel
        return CompletionBatchUi(
            tracksAdded = tracksAdded,
            title = title,
            embedTags = batch.firstOrNull()?.embedTags ?: first.embedTags,
        )
    }

    private companion object {
        const val RECENT_LIMIT = 20
    }
}
