package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlayEventDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: PlayEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<PlayEventEntity>)

    @Query("SELECT * FROM play_events ORDER BY playedAtUtc DESC")
    fun observeAll(): Flow<List<PlayEventEntity>>

    @Query("SELECT * FROM play_events WHERE trackId = :trackId ORDER BY playedAtUtc")
    fun observeForTrack(trackId: String): Flow<List<PlayEventEntity>>

    @Query("UPDATE play_events SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun reassignTrack(fromTrackId: String, toTrackId: String)

    @Query("SELECT * FROM play_events WHERE synced = 0 ORDER BY playedAtUtc")
    suspend fun unsynced(): List<PlayEventEntity>

    @Query("SELECT COUNT(*) FROM play_events WHERE synced = 0")
    fun observeUnsyncedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM play_events")
    fun observeCount(): Flow<Int>

    @Query("UPDATE play_events SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Upsert
    suspend fun upsertAll(events: List<PlayEventEntity>)
}
