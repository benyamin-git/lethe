package dev.benyamin.lethe.data.stats

import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * Local-first access to the play history. Events are append-only once written;
 * [PlayEventDao.markSynced] only flips the local sync flag and never changes
 * the recorded listening data.
 */
@Singleton
class PlayEventRepository @Inject constructor(
    private val playEventDao: PlayEventDao,
) {

    fun observeAll(): Flow<List<PlayEventEntity>> = playEventDao.observeAll()

    fun observeForTrack(trackId: String): Flow<List<PlayEventEntity>> =
        playEventDao.observeForTrack(trackId)

    suspend fun record(event: PlayEventEntity) {
        playEventDao.insert(event)
    }

    suspend fun unsynced(): List<PlayEventEntity> = playEventDao.unsynced()

    suspend fun markSynced(ids: List<String>) {
        if (ids.isNotEmpty()) {
            playEventDao.markSynced(ids)
        }
    }
}
