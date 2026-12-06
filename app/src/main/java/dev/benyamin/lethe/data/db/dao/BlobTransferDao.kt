package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.BlobDirection
import dev.benyamin.lethe.data.db.entity.BlobTransferEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BlobTransferDao {

    @Query("SELECT * FROM blob_transfers ORDER BY updatedAt")
    fun observeAll(): Flow<List<BlobTransferEntity>>

    @Query(
        "SELECT * FROM blob_transfers WHERE direction = :direction AND state != 'complete' " +
            "ORDER BY updatedAt",
    )
    suspend fun pending(direction: BlobDirection): List<BlobTransferEntity>

    @Query(
        "SELECT * FROM blob_transfers WHERE hash = :hash AND direction = :direction",
    )
    suspend fun get(hash: String, direction: BlobDirection): BlobTransferEntity?

    @Upsert
    suspend fun upsert(transfer: BlobTransferEntity)

    @Query("DELETE FROM blob_transfers WHERE hash = :hash AND direction = :direction")
    suspend fun delete(hash: String, direction: BlobDirection)
}
