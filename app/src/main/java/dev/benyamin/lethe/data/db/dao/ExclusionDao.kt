package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExclusionDao {

    @Query("SELECT * FROM exclusions ORDER BY createdAt")
    fun observeAll(): Flow<List<ExclusionEntity>>

    @Query("SELECT * FROM exclusions ORDER BY createdAt")
    suspend fun getAll(): List<ExclusionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM exclusions WHERE trackId = :trackId)")
    fun observeIsExcluded(trackId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM exclusions WHERE trackId = :trackId)")
    suspend fun isExcluded(trackId: String): Boolean

    @Upsert
    suspend fun insert(exclusion: ExclusionEntity)

    @Upsert
    suspend fun insertAll(exclusions: List<ExclusionEntity>)

    @Query("DELETE FROM exclusions WHERE trackId = :trackId")
    suspend fun delete(trackId: String)

    @Query("DELETE FROM exclusions")
    suspend fun deleteAll()
}
