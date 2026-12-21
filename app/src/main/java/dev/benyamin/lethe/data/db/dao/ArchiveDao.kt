package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity

/**
 * Whole-library reads and the replace used by the app-data archive. Kept in a
 * separate DAO so a backup never starts a long-lived UI observer just to take
 * a consistent snapshot.
 */
@Dao
interface ArchiveDao {

    @Query("SELECT * FROM tracks ORDER BY addedAt, id")
    suspend fun tracks(): List<TrackEntity>

    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE, id")
    suspend fun playlists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_items ORDER BY playlistId, position, id")
    suspend fun playlistItems(): List<PlaylistItemEntity>

    @Query("SELECT * FROM play_events ORDER BY playedAtUtc, id")
    suspend fun playEvents(): List<PlayEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTracks(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylists(playlists: List<PlaylistEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItems(items: List<PlaylistItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlayEvents(events: List<PlayEventEntity>)

    @Query("DELETE FROM playlist_items")
    suspend fun deletePlaylistItems()

    @Query("DELETE FROM playlists")
    suspend fun deletePlaylists()

    @Query("DELETE FROM tracks")
    suspend fun deleteTracks()

    @Query("DELETE FROM play_events")
    suspend fun deletePlayEvents()

    @Query("DELETE FROM download_items")
    suspend fun deleteDownloadItems()

    /**
     * Replaces every archived table in one transaction, so a process death
     * never leaves a half-restored library. FTS triggers follow the inserts.
     * Download queue/history is device-local and cleared with the old library.
     */
    @Transaction
    suspend fun replaceAll(
        tracks: List<TrackEntity>,
        playlists: List<PlaylistEntity>,
        items: List<PlaylistItemEntity>,
        events: List<PlayEventEntity>,
    ) {
        deletePlaylistItems()
        deletePlaylists()
        deletePlayEvents()
        deleteTracks()
        deleteDownloadItems()

        insertTracks(tracks)
        insertPlaylists(playlists)
        insertPlaylistItems(items)
        insertPlayEvents(events)
    }
}
