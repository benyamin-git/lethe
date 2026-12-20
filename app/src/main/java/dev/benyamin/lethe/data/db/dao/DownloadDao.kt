package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query(
        "SELECT * FROM download_items WHERE status IN " +
            "('Queued','Downloading','Converting','Importing','Failed') " +
            "ORDER BY createdAt ASC, id ASC",
    )
    fun observeActive(): Flow<List<DownloadItemEntity>>

    @Query(
        "SELECT * FROM download_items WHERE status = 'Completed' " +
            "ORDER BY completedAt DESC LIMIT :limit",
    )
    fun observeRecent(limit: Int = 20): Flow<List<DownloadItemEntity>>

    @Query("SELECT * FROM download_items WHERE batchId = :batchId")
    fun observeBatchItems(batchId: String): Flow<List<DownloadItemEntity>>

    @Query("SELECT * FROM download_items WHERE id = :id")
    suspend fun getById(id: String): DownloadItemEntity?

    @Query(
        "SELECT * FROM download_items WHERE status = 'Queued' " +
            "ORDER BY createdAt ASC, id ASC LIMIT 1",
    )
    suspend fun getNextQueued(): DownloadItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<DownloadItemEntity>)

    @Upsert
    suspend fun upsert(item: DownloadItemEntity)

    @Query("DELETE FROM download_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM download_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM download_items WHERE status = 'Completed'")
    suspend fun deleteCompleted()

    @Query("DELETE FROM download_items WHERE trackId IN (:trackIds)")
    suspend fun deleteByTrackIds(trackIds: List<String>)

    @Query(
        "DELETE FROM download_items WHERE id IN (" +
            "SELECT id FROM download_items WHERE status = 'Completed' " +
            "ORDER BY completedAt DESC LIMIT -1 OFFSET :keep)",
    )
    suspend fun pruneCompleted(keep: Int = 20)

    @Query("DELETE FROM download_items WHERE status != 'Completed'")
    suspend fun deleteActive()

    @Query(
        "UPDATE download_items SET status = 'Queued', progress = 0, etaSeconds = NULL, " +
            "errorKind = NULL, startedAt = NULL, updatedAt = :now " +
            "WHERE status IN ('Downloading','Converting','Importing')",
    )
    suspend fun resetInFlight(now: Long)
}
