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

    /** Includes tombstones, so a remote restore keeps the original timestamps. */
    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getAnyById(id: String): PlaylistEntity?

    @Query(
        """
        SELECT p.*,
            COUNT(t.id) AS trackCount,
            COALESCE(SUM(t.durationMs), 0) AS totalDurationMs,
            GROUP_CONCAT(DISTINCT t.artworkHash) AS artworkHashes
        FROM playlists p
        LEFT JOIN playlist_items pi ON pi.playlistId = p.id
        LEFT JOIN tracks t ON t.id = pi.trackId AND t.deletedAt IS NULL
        WHERE p.deletedAt IS NULL
        GROUP BY p.id
        ORDER BY p.name COLLATE NOCASE
        """,
    )
    fun observeSummaries(): Flow<List<PlaylistSummaryRow>>

    @Query(
        """
        SELECT p.*,
            COUNT(t.id) AS trackCount,
            COALESCE(SUM(t.durationMs), 0) AS totalDurationMs,
            GROUP_CONCAT(DISTINCT t.artworkHash) AS artworkHashes
        FROM playlists p
        LEFT JOIN playlist_items pi ON pi.playlistId = p.id
        LEFT JOIN tracks t ON t.id = pi.trackId AND t.deletedAt IS NULL
        WHERE p.deletedAt IS NULL AND p.name LIKE :pattern ESCAPE '\'
        GROUP BY p.id
        ORDER BY p.name COLLATE NOCASE
        LIMIT :limit
        """,
    )
    suspend fun searchSummaries(pattern: String, limit: Int): List<PlaylistSummaryRow>

    @Query("SELECT * FROM playlists WHERE dirty = 1")
    fun observeDirty(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE dirty = 1")
    suspend fun getDirty(): List<PlaylistEntity>

    @Query(
        "UPDATE playlists SET baseRevision = :revision, dirty = 0 " +
            "WHERE id = :id AND updatedAt = :updatedAt",
    )
    suspend fun markSynced(id: String, revision: Long, updatedAt: Long)

    @Query(
        "UPDATE playlists SET deletedAt = :deletedAt, updatedAt = :deletedAt, " +
            "baseRevision = :revision, dirty = 0 WHERE id = :id",
    )
    suspend fun applyRemoteDelete(id: String, deletedAt: Long, revision: Long)

    @Transaction
    suspend fun replaceWithItems(playlist: PlaylistEntity, items: List<PlaylistItemEntity>) {
        upsert(playlist)
        replaceItems(playlist.id, items)
    }

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position")
    fun observeItems(playlistId: String): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position")
    suspend fun getItems(playlistId: String): List<PlaylistItemEntity>

    @Query(
        "SELECT DISTINCT pi.playlistId FROM playlist_items pi " +
            "JOIN playlists p ON p.id = pi.playlistId " +
            "WHERE pi.trackId = :trackId AND p.deletedAt IS NULL",
    )
    suspend fun playlistIdsForTrack(trackId: String): List<String>

    @Query("UPDATE playlists SET updatedAt = :now, dirty = 1 WHERE id IN (:ids)")
    suspend fun markDirty(ids: List<String>, now: Long)

    @Query("DELETE FROM playlist_items WHERE trackId = :trackId")
    suspend fun deleteItemsForTrack(trackId: String)

    /** Removing a track bumps every playlist it belonged to, so they sync. */
    @Transaction
    suspend fun removeTrackFromPlaylists(trackId: String, now: Long): Int {
        val ids = playlistIdsForTrack(trackId)
        deleteItemsForTrack(trackId)
        if (ids.isNotEmpty()) {
            markDirty(ids, now)
        }
        return ids.size
    }

    @Upsert
    suspend fun upsert(playlist: PlaylistEntity)

    @Upsert
    suspend fun upsertItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun clearItems(playlistId: String)

    @Query("UPDATE playlist_items SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun reassignTrack(fromTrackId: String, toTrackId: String)

    @Query("DELETE FROM playlist_items WHERE id = :itemId")
    suspend fun deleteItem(itemId: String)

    @Query("UPDATE playlist_items SET position = :position WHERE id = :itemId")
    suspend fun updateItemPosition(itemId: String, position: Double)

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
