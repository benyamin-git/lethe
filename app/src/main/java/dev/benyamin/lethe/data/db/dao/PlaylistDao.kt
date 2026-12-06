package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Query("SELECT * FROM playlists WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id AND deletedAt IS NULL")
    fun observeById(id: String): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE dirty = 1")
    fun observeDirty(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE dirty = 1")
    suspend fun getDirty(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position")
    fun observeItems(playlistId: String): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position")
    suspend fun getItems(playlistId: String): List<PlaylistItemEntity>

    @Upsert
    suspend fun upsert(playlist: PlaylistEntity)

    @Upsert
    suspend fun upsertItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun clearItems(playlistId: String)

    @Transaction
    suspend fun replaceItems(playlistId: String, items: List<PlaylistItemEntity>) {
        clearItems(playlistId)
        if (items.isNotEmpty()) {
            upsertItems(items)
        }
    }

    @Query(
        "UPDATE playlists SET deletedAt = :deletedAt, updatedAt = :deletedAt, dirty = 1 " +
            "WHERE id = :id",
    )
    suspend fun markDeleted(id: String, deletedAt: Long)
}
