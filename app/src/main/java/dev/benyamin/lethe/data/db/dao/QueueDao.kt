package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.PlayerStateEntity
import dev.benyamin.lethe.data.db.entity.QueueItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueDao {

    @Query("SELECT * FROM queue_items ORDER BY originalPosition")
    fun observeItems(): Flow<List<QueueItemEntity>>

    @Query("SELECT * FROM queue_items ORDER BY originalPosition")
    suspend fun getItems(): List<QueueItemEntity>

    @Upsert
    suspend fun upsert(item: QueueItemEntity)

    @Upsert
    suspend fun upsertAll(items: List<QueueItemEntity>)

    @Query("SELECT * FROM player_state WHERE id = 1")
    suspend fun getPlayerState(): PlayerStateEntity?

    @Upsert
    suspend fun upsertPlayerState(state: PlayerStateEntity)

    @Query("DELETE FROM queue_items")
    suspend fun clear()

    @Query("DELETE FROM queue_items WHERE id = :itemId")
    suspend fun deleteItem(itemId: String)

    @Query(
        "UPDATE queue_items SET originalPosition = :originalPosition, " +
            "shufflePosition = :shufflePosition WHERE id = :id",
    )
    suspend fun updatePosition(id: String, originalPosition: Int, shufflePosition: Int)

    @Transaction
    suspend fun updatePositions(items: List<QueueItemEntity>) {
        items.forEach { updatePosition(it.id, it.originalPosition, it.shufflePosition) }
    }

    @Transaction
    suspend fun replaceAll(items: List<QueueItemEntity>) {
        clear()
        if (items.isNotEmpty()) {
            upsertAll(items)
        }
    }
}
