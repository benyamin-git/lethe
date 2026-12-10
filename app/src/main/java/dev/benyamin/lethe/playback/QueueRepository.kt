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
import kotlinx.coroutines.flow.combine
import kotlin.random.Random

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
        observeResolvedEntries(sortByShufflePosition = false)

    /** Entries in play order, including the active shuffle order. */
    fun observePlaybackEntries(): Flow<List<QueueEntry>> =
        observeResolvedEntries(sortByShufflePosition = true)

    /**
     * Room invalidates a query per table, so a flow that only reads
     * `queue_items` never re-emits after a heart tap. Folding the favourite ids
     * in keeps the resolved [QueueEntry.track] flag live on Now Playing and in
     * the queue.
     */
    private fun observeResolvedEntries(
        sortByShufflePosition: Boolean,
    ): Flow<List<QueueEntry>> = combine(
        queueDao.observeItems(),
        trackDao.observeFavouriteIds(),
    ) { items, _ ->
        val ordered = if (sortByShufflePosition) {
            items.sortedBy { item -> item.shufflePosition }
        } else {
            items
        }
        resolveEntries(ordered)
    }

    /** Removes one queue entry and closes the gap in the play order. */
    suspend fun removeItem(itemId: String) {
        queueDao.deleteItem(itemId)
        renumber()
    }

    /**
     * Moves the entry at [fromIndex] so it ends up at [toIndex], then rewrites
     * the relevant positions. [shuffle] selects the play order; the untouched
     * original order still comes back when shuffle is turned off.
     */
    suspend fun moveItem(fromIndex: Int, toIndex: Int, shuffle: Boolean = false): Boolean {
        val items = if (shuffle) {
            queueDao.getItems().sortedBy { item -> item.shufflePosition }
        } else {
            queueDao.getItems()
        }.toMutableList()
        if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) {
            return false
        }
        val moved = items.removeAt(fromIndex)
        items.add(toIndex, moved)
        queueDao.updatePositions(
            items.mapIndexed { index, item ->
                if (shuffle) {
                    item.copy(shufflePosition = index)
                } else {
                    item.copy(originalPosition = index, shufflePosition = index)
                }
            },
        )
        return true
    }

    suspend fun clear() = queueDao.clear()

    /**
     * Writes a fresh shuffled play order into [QueueItemEntity.shufflePosition]
     * without touching the original order. With more than one entry the new
     * order always differs from the current one, so pressing shuffle is
     * visible even when the random source happens to repeat itself.
     */
    suspend fun shuffle(random: Random = Random.Default): List<QueueEntry> {
        val items = queueDao.getItems()
        if (items.size <= 1) {
            return playbackEntries()
        }

        val order = items.indices.shuffled(random).toMutableList()
        if (order == items.indices.toList()) {
            val first = order[0]
            order[0] = order[1]
            order[1] = first
        }

        val positions = IntArray(items.size)
        order.forEachIndexed { position, originalIndex ->
            positions[originalIndex] = position
        }
        queueDao.upsertAll(
            items.mapIndexed { index, item ->
                item.copy(shufflePosition = positions[index])
            },
        )
        return playbackEntries()
    }

    /** Copies the untouched original order back into the play order. */
    suspend fun restoreOriginalOrder(): List<QueueEntry> {
        val items = queueDao.getItems()
        queueDao.upsertAll(
            items.map { item ->
                item.copy(shufflePosition = item.originalPosition)
            },
        )
        return playbackEntries()
    }

    /** Entries in the order the player should play them. */
    suspend fun playbackEntries(): List<QueueEntry> =
        resolveEntries(queueDao.getItems().sortedBy { item -> item.shufflePosition })

    /** Closes gaps in both the original and the play order after a removal. */
    private suspend fun renumber() {
        val items = queueDao.getItems()
        val original = items
            .sortedBy { item -> item.originalPosition }
            .mapIndexed { index, item -> item.id to index }
            .toMap()
        val playOrder = items
            .sortedBy { item -> item.shufflePosition }
            .mapIndexed { index, item -> item.id to index }
            .toMap()
        val changed = items.mapNotNull { item ->
            val originalPosition = original.getValue(item.id)
            val shufflePosition = playOrder.getValue(item.id)
            if (
                item.originalPosition == originalPosition &&
                item.shufflePosition == shufflePosition
            ) {
                null
            } else {
                item.copy(
                    originalPosition = originalPosition,
                    shufflePosition = shufflePosition,
                )
            }
        }
        if (changed.isNotEmpty()) {
            queueDao.updatePositions(changed)
        }
    }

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
