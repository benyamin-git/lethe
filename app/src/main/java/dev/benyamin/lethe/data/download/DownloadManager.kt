package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.util.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import dev.benyamin.lethe.work.DownloadScheduler

@Singleton
class DownloadManager @Inject constructor(
    private val repository: DownloadRepository,
    private val activeJobs: DownloadActiveJobs,
    private val scheduler: DownloadScheduler,
    private val clock: Clock,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    suspend fun enqueue(
        preview: DownloadPreview,
        selected: List<PreviewEntry>,
        options: DownloadOptions,
        sourceUrl: String,
    ) {
        if (selected.isEmpty()) {
            return
        }
        val batchId = UUID.randomUUID().toString()
        val now = clock.now()
        val playlistTitle = if (preview.kind == PreviewKind.Playlist) preview.title else null
        val items = selected.map { entry ->
            DownloadItemEntity(
                id = UUID.randomUUID().toString(),
                batchId = batchId,
                batchTotal = selected.size,
                youtubeId = entry.youtubeId,
                sourceUrl = sourceUrl.trim(),
                kind = preview.kind.wireName,
                title = entry.title.ifBlank { preview.title },
                artist = entry.artist.ifBlank { preview.channel },
                channel = preview.channel,
                playlistTitle = playlistTitle,
                playlistIndex = entry.playlistIndex,
                durationMs = entry.durationMs,
                thumbnailUrl = preview.thumbnailUrl,
                format = options.format.wireName,
                embedTags = options.embedTags,
                status = DownloadItemStatus.Queued.wireName,
                progress = 0,
                etaSeconds = null,
                errorKind = null,
                trackId = null,
                blobHash = null,
                artworkHash = null,
                createdAt = now,
                startedAt = null,
                completedAt = null,
                updatedAt = now,
            )
        }
        repository.insertAll(items)
        scheduler.enqueue()
    }

    suspend fun retry(itemId: String) {
        if (repository.retry(itemId)) {
            scheduler.enqueue()
        }
    }

    suspend fun cancelItem(itemId: String) {
        if (activeJobs.cancel(itemId)) {
            repository.deleteById(itemId)
            return
        }
        repository.deleteQueuedOrFailed(itemId)
    }

    suspend fun cancelAll() {
        activeJobs.cancelAll()
        repository.deleteActiveAndQueued()
        scheduler.cancel()
    }

    suspend fun clearRecent() {
        repository.clearRecent()
    }

    fun ensureRunning() {
        scope.launch {
            val hasWork = repository.observeActive().first().any { item ->
                item.status in ACTIVE_STATUSES
            }
            if (hasWork) {
                scheduler.enqueue()
            }
        }
    }

    private companion object {
        val ACTIVE_STATUSES = setOf(
            DownloadItemStatus.Queued.wireName,
            DownloadItemStatus.Downloading.wireName,
            DownloadItemStatus.Converting.wireName,
            DownloadItemStatus.Importing.wireName,
        )
    }
}
