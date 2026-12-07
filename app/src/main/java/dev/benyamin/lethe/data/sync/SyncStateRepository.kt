package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.SyncStateDao
import dev.benyamin.lethe.data.db.entity.SyncStateEntity
import dev.benyamin.lethe.util.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * Reads and writes the single sync_state row. The cursor only moves forward
 * after a pull page has been applied, so a crash resumes from a safe point.
 */
@Singleton
class SyncStateRepository @Inject constructor(
    private val dao: SyncStateDao,
    private val clock: Clock,
) {

    fun observe(): Flow<SyncStateEntity?> = dao.get()

    suspend fun snapshot(): SyncStateEntity = dao.getNow() ?: SyncStateEntity(
        serverId = null,
        cursor = 0,
        lastPullAt = null,
        lastPushAt = null,
        lastError = null,
    )

    suspend fun setServerId(serverId: String?) {
        update { state -> state.copy(serverId = serverId) }
    }

    suspend fun setCursor(cursor: Long, pulledAt: Long = clock.now()) {
        update { state ->
            state.copy(cursor = cursor, lastPullAt = pulledAt, lastError = null)
        }
    }

    suspend fun setPushCompleted(pushedAt: Long = clock.now()) {
        update { state -> state.copy(lastPushAt = pushedAt, lastError = null) }
    }

    suspend fun setError(message: String?) {
        update { state -> state.copy(lastError = message) }
    }

    private suspend fun update(transform: (SyncStateEntity) -> SyncStateEntity) {
        dao.upsert(transform(snapshot()))
    }
}
