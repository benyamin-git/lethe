package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity

@Dao
interface BlobTrashDao {

    @Query("SELECT * FROM blob_trash WHERE published = 0 ORDER BY createdAt")
    suspend fun pending(): List<BlobTrashEntity>

    @Upsert
    suspend fun insert(trash: BlobTrashEntity)

    @Upsert
    suspend fun insertAll(trash: List<BlobTrashEntity>)

    @Query("UPDATE blob_trash SET published = 1 WHERE hash = :hash")
    suspend fun markPublished(hash: String)

    @Query("DELETE FROM blob_trash WHERE hash = :hash")
    suspend fun delete(hash: String)

    @Query("DELETE FROM blob_trash")
    suspend fun deleteAll()
}
