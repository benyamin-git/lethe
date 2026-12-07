package dev.benyamin.lethe.playback

import dev.benyamin.lethe.data.db.dao.QueueDao
import dev.benyamin.lethe.data.db.entity.PlayerStateEntity
import dev.benyamin.lethe.util.Clock
import javax.inject.Inject
import javax.inject.Singleton

data class SavedPlayerState(
    val currentItemId: String?,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: RepeatMode,
)

/**
 * Persists the queue item the player was on, its position and both playback
 * modes. [SavedPlayerState.currentItemId] is the queue item ID; older rows may
 * still hold a track ID and the controller accepts that as a fallback.
 */
@Singleton
class PlayerStateRepository @Inject constructor(
    private val queueDao: QueueDao,
    private val clock: Clock,
) {

    suspend fun save(
        currentItemId: String?,
        positionMs: Long,
        shuffle: Boolean,
        repeat: RepeatMode,
    ) {
        queueDao.upsertPlayerState(
            PlayerStateEntity(
                currentItemId = currentItemId,
                positionMs = positionMs.coerceAtLeast(0L),
                shuffle = shuffle,
                repeat = repeat.wireValue,
                updatedAt = clock.now(),
            ),
        )
    }

    suspend fun restore(): SavedPlayerState? {
        val state = queueDao.getPlayerState() ?: return null
        return SavedPlayerState(
            currentItemId = state.currentItemId,
            positionMs = state.positionMs.coerceAtLeast(0L),
            shuffle = state.shuffle,
            repeat = RepeatMode.fromWire(state.repeat),
        )
    }
}
