package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {

    @Query("SELECT * FROM tracks WHERE id = :id AND deletedAt IS NULL")
    fun observeById(id: String): Flow<TrackEntity?>

    @Query("SELECT * FROM tracks WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE dirty = 1")
    fun observeDirty(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE dirty = 1")
    suspend fun getDirty(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE deletedAt IS NULL ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM tracks WHERE deletedAt IS NULL")
    fun observeCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(fileSize), 0) FROM tracks WHERE deletedAt IS NULL")
    fun observeLibrarySize(): Flow<Long>

    @Query("SELECT * FROM tracks WHERE blobHash = :hash LIMIT 1")
    suspend fun getAnyByBlobHash(hash: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id IN (:ids) AND deletedAt IS NULL")
    suspend fun getByIds(ids: List<String>): List<TrackEntity>

    @Upsert
    suspend fun upsert(track: TrackEntity)

    @Upsert
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query(
        "UPDATE tracks SET deletedAt = :deletedAt, updatedAt = :deletedAt, dirty = 1 " +
            "WHERE id = :id",
    )
    suspend fun markDeleted(id: String, deletedAt: Long)
}
