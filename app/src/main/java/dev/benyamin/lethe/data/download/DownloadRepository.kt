package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.db.dao.DownloadDao
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.util.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class DownloadRepository @Inject constructor(
    private val dao: DownloadDao,
    private val clock: Clock,
) {

    private val mutex = Mutex()

    fun observeActive(): Flow<List<DownloadItemEntity>> = dao.observeActive()

    fun observeRecent(limit: Int = 20): Flow<List<DownloadItemEntity>> = dao.observeRecent(limit)

    fun observeBatchItems(batchId: String): Flow<List<DownloadItemEntity>> =
        dao.observeBatchItems(batchId)

    suspend fun insertAll(items: List<DownloadItemEntity>) = mutex.withLock {
        dao.insertAll(items)
    }

    suspend fun getNextQueued(): DownloadItemEntity? = dao.getNextQueued()

    suspend fun claimNextQueued(): DownloadItemEntity? = mutex.withLock {
        val item = dao.getNextQueued() ?: return@withLock null
        val now = clock.now()
        val claimed = item.copy(
            status = DownloadItemStatus.Downloading.wireName,
            progress = 0,
            etaSeconds = null,
            errorKind = null,
            startedAt = now,
            updatedAt = now,
        )
        dao.upsert(claimed)
        claimed
    }

    suspend fun updateProgress(
        id: String,
        status: DownloadItemStatus,
        progress: Int,
        etaSeconds: Long?,
    ) = mutex.withLock {
        val item = dao.getById(id) ?: return@withLock
        if (item.status == DownloadItemStatus.Completed.wireName) {
            return@withLock
        }
        dao.upsert(
            item.copy(
                status = status.wireName,
                progress = progress.coerceIn(0, 100),
                etaSeconds = etaSeconds?.coerceAtLeast(0),
                errorKind = null,
                updatedAt = clock.now(),
            ),
        )
    }

    suspend fun markCompleted(
        id: String,
        trackId: String,
        blobHash: String?,
        artworkHash: String?,
    ) = mutex.withLock {
        val item = dao.getById(id) ?: return@withLock
        val now = clock.now()
        dao.upsert(
            item.copy(
                status = DownloadItemStatus.Completed.wireName,
                progress = 100,
                etaSeconds = null,
                errorKind = null,
                trackId = trackId,
                blobHash = blobHash,
                artworkHash = artworkHash,
                completedAt = now,
                updatedAt = now,
            ),
        )
        dao.pruneCompleted(RECENT_LIMIT, item.batchId)
    }

    suspend fun markFailed(id: String, error: DownloadErrorKind) = mutex.withLock {
        val item = dao.getById(id) ?: return@withLock
        dao.upsert(
            item.copy(
                status = DownloadItemStatus.Failed.wireName,
                errorKind = error.wireName,
                etaSeconds = null,
                updatedAt = clock.now(),
            ),
        )
    }

    suspend fun retry(id: String): Boolean = mutex.withLock {
        val item = dao.getById(id) ?: return@withLock false
        if (item.status != DownloadItemStatus.Failed.wireName) {
            return@withLock false
        }
        dao.upsert(
            item.copy(
                status = DownloadItemStatus.Queued.wireName,
                progress = 0,
                etaSeconds = null,
                errorKind = null,
                startedAt = null,
                completedAt = null,
                updatedAt = clock.now(),
            ),
        )
        true
    }

    suspend fun deleteQueuedOrFailed(id: String): Boolean = mutex.withLock {
        val item = dao.getById(id) ?: return@withLock false
        if (
            item.status != DownloadItemStatus.Queued.wireName &&
            item.status != DownloadItemStatus.Failed.wireName
        ) {
            return@withLock false
        }
        dao.deleteById(id)
        true
    }

    suspend fun deleteById(id: String) = mutex.withLock {
        dao.deleteById(id)
    }

    suspend fun deleteActiveAndQueued() = mutex.withLock {
        dao.deleteActive()
    }

    suspend fun resetInFlight() = mutex.withLock {
        dao.resetInFlight(clock.now())
    }

    suspend fun pruneCompleted(keep: Int = RECENT_LIMIT) = mutex.withLock {
        dao.pruneCompleted(keep, null)
    }

    suspend fun clearRecent() = mutex.withLock {
        dao.deleteCompleted()
    }

    suspend fun deleteHistoryForTracks(trackIds: List<String>) {
        if (trackIds.isEmpty()) {
            return
        }
        mutex.withLock {
            dao.deleteByTrackIds(trackIds)
        }
    }

    suspend fun getById(id: String): DownloadItemEntity? = dao.getById(id)

    private companion object {
        const val RECENT_LIMIT = 20
    }
}
