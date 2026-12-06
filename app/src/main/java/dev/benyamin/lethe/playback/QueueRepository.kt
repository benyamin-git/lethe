package dev.benyamin.lethe.playback

import dev.benyamin.lethe.data.db.dao.QueueDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.QueueItemEntity
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.util.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class QueueEntry(
    val item: QueueItemEntity,
    val track: Track,
)

@Singleton
class QueueRepository @Inject constructor(
    private val queueDao: QueueDao,
    private val trackDao: TrackDao,
    private val clock: Clock,
) {

    suspend fun replace(trackIds: List<String>): List<QueueEntry> {
        val addedAt = clock.now()
        val items = trackIds.mapIndexed { index, trackId ->
            QueueItemEntity(
                id = UUID.randomUUID().toString(),
                trackId = trackId,
                originalPosition = index,
                shufflePosition = index,
                addedAt = addedAt,
            )
        }
        queueDao.replaceAll(items)
        return entries()
    }

    suspend fun entries(): List<QueueEntry> = resolveEntries(queueDao.getItems())

    fun observeEntries(): Flow<List<QueueEntry>> =
        queueDao.observeItems().map { items -> resolveEntries(items) }

    private suspend fun resolveEntries(items: List<QueueItemEntity>): List<QueueEntry> {
        if (items.isEmpty()) {
            return emptyList()
        }

        val tracks = trackDao.getByIds(items.map { it.trackId }.distinct())
            .associateBy { it.id }
        return items.mapNotNull { item ->
            tracks[item.trackId]?.let { entity ->
                QueueEntry(item = item, track = entity.toTrack())
            }
        }
    }
}
