package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ConflictDao {

    @Query("SELECT COUNT(*) FROM conflicts")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM conflicts ORDER BY createdAt")
    fun observeAll(): Flow<List<ConflictEntity>>

    @Query("SELECT * FROM conflicts ORDER BY createdAt")
    suspend fun getAll(): List<ConflictEntity>

    @Upsert
    suspend fun insert(conflict: ConflictEntity)

    @Query("DELETE FROM conflicts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM conflicts")
    suspend fun deleteAll()
}
