package dev.benyamin.lethe.data.db.dao

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import androidx.paging.PagingSource
import dev.benyamin.lethe.data.db.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

/** A track row plus the device-local state that is derived from other tables. */
data class TrackRecord(
    @Embedded val track: TrackEntity,
    @ColumnInfo(name = "isExcluded") val isExcluded: Boolean,
    @ColumnInfo(name = "isMissing") val isMissing: Boolean,
)

@Dao
interface TrackDao {

    @Query("SELECT * FROM tracks WHERE id = :id AND deletedAt IS NULL")
    fun observeById(id: String): Flow<TrackEntity?>

    @Query("SELECT * FROM tracks WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): TrackEntity?

    /** Includes tombstones, so a remote restore keeps the old file path. */
    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun getAnyById(id: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE dirty = 1")
    fun observeDirty(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE dirty = 1")
    suspend fun getDirty(): List<TrackEntity>

    @Query(
        "UPDATE tracks SET baseRevision = :revision, dirty = 0 " +
            "WHERE id = :id AND updatedAt = :updatedAt",
    )
    suspend fun markSynced(id: String, revision: Long, updatedAt: Long)

    @Query(
        "UPDATE tracks SET deletedAt = :deletedAt, updatedAt = :deletedAt, " +
            "baseRevision = :revision, dirty = 0 WHERE id = :id",
    )
    suspend fun applyRemoteDelete(id: String, deletedAt: Long, revision: Long)

    @Query("SELECT * FROM tracks WHERE deletedAt IS NULL ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT t.*,
            EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
            (t.filePath = '') AS isMissing
        FROM tracks t
        WHERE t.deletedAt IS NULL
        ORDER BY t.addedAt DESC, t.title COLLATE NOCASE
        LIMIT :limit
        """,
    )
    fun observeRecentlyAdded(limit: Int): Flow<List<TrackRecord>>

    @Query(
        """
        SELECT t.*,
            EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
            (t.filePath = '') AS isMissing
        FROM tracks t
        WHERE t.deletedAt IS NULL AND t.favourite = 1
        ORDER BY t.title COLLATE NOCASE
        """,
    )
    fun observeFavourites(): Flow<List<TrackRecord>>

    @Query("SELECT COUNT(*) FROM tracks WHERE deletedAt IS NULL AND favourite = 1")
    fun observeFavouriteCount(): Flow<Int>

    /**
     * Favourite ids as their own flow: Room invalidates per table, so queue
     * queries that only read `queue_items` would not re-emit after a heart tap.
     */
    @Query("SELECT id FROM tracks WHERE deletedAt IS NULL AND favourite = 1")
    fun observeFavouriteIds(): Flow<List<String>>

    @Query(
        "UPDATE tracks SET favourite = :favourite, updatedAt = :updatedAt, dirty = 1 " +
            "WHERE id = :id AND deletedAt IS NULL",
    )
    suspend fun setFavourite(id: String, favourite: Boolean, updatedAt: Long)

    @Query(
        """
        SELECT t.*,
            EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
            (t.filePath = '') AS isMissing
        FROM tracks t
        WHERE t.deletedAt IS NULL
            AND (COALESCE(NULLIF(t.albumArtist, ''), t.artist) || '|' || t.album) = :key
        ORDER BY COALESCE(t.discNo, 0) ASC,
            COALESCE(t.trackNo, 0) ASC,
            t.title COLLATE NOCASE ASC
        """,
    )
    fun observeAlbumTracks(key: String): Flow<List<TrackRecord>>

    @Query(
        """
        SELECT t.*,
            EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
            (t.filePath = '') AS isMissing
        FROM tracks t
        WHERE t.deletedAt IS NULL AND t.artist = :artist
        ORDER BY t.album COLLATE NOCASE ASC,
            COALESCE(t.discNo, 0) ASC,
            COALESCE(t.trackNo, 0) ASC,
            t.title COLLATE NOCASE ASC
        """,
    )
    fun observeArtistTracks(artist: String): Flow<List<TrackRecord>>

    @Query(
        """
        SELECT COALESCE(NULLIF(albumArtist, ''), artist) || '|' || album AS `key`,
            album AS title,
            COALESCE(NULLIF(albumArtist, ''), artist) AS albumArtist,
            MIN(year) AS year,
            MAX(artworkHash) AS artworkHash,
            COUNT(*) AS trackCount,
            COALESCE(SUM(durationMs), 0) AS totalDurationMs
        FROM tracks
        WHERE deletedAt IS NULL AND artist = :artist
        GROUP BY COALESCE(NULLIF(albumArtist, ''), artist), album
        ORDER BY album COLLATE NOCASE ASC, albumArtist COLLATE NOCASE ASC
        """,
    )
    fun observeArtistAlbums(artist: String): Flow<List<AlbumSummaryRow>>

    @Query(
        """
        SELECT t.*,
            EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
            (t.filePath = '') AS isMissing
        FROM tracks t
        WHERE t.deletedAt IS NULL AND t.genre = :genre
        ORDER BY t.title COLLATE NOCASE ASC
        """,
    )
    fun observeGenreTracks(genre: String): Flow<List<TrackRecord>>

    @Query(
        """
        SELECT t.*,
            EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
            (t.filePath = '') AS isMissing
        FROM tracks t
        WHERE t.deletedAt IS NULL
            AND substr(t.relativePath, 1, length(:folderPath) + 1) = :folderPath || '/'
            AND instr(substr(t.relativePath, length(:folderPath) + 2), '/') = 0
        ORDER BY t.title COLLATE NOCASE ASC
        """,
    )
    fun observeFolderTracks(folderPath: String): Flow<List<TrackRecord>>

    @Query("SELECT relativePath FROM tracks WHERE deletedAt IS NULL")
    suspend fun getRelativePaths(): List<String>

    @Query(
        """
        SELECT id FROM tracks
        WHERE deletedAt IS NULL
            AND substr(relativePath, 1, length(:folder) + 1) = :folder || '/'
        """,
    )
    suspend fun getIdsUnderFolder(folder: String): List<String>

    @Query("SELECT COUNT(*) FROM tracks WHERE deletedAt IS NULL")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM tracks WHERE deletedAt IS NULL AND filePath != ''")
    fun observeLocalCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(fileSize), 0) FROM tracks WHERE deletedAt IS NULL AND filePath != ''")
    fun observeLibrarySize(): Flow<Long>

    @Query("SELECT * FROM tracks WHERE blobHash = :hash LIMIT 1")
    suspend fun getAnyByBlobHash(hash: String): TrackEntity?

    /** Rows whose canonical blob differs from the file currently on disk. */
    @Query("SELECT COUNT(*) FROM tracks WHERE blobHash = :hash AND deletedAt IS NULL")
    suspend fun countLiveByBlobHash(hash: String): Int

    @Query(
        "SELECT * FROM tracks WHERE downloadHash IS NOT NULL " +
            "AND deletedAt IS NULL ORDER BY addedAt",
    )
    suspend fun getPendingDownloads(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id IN (:ids) AND deletedAt IS NULL")
    suspend fun getByIds(ids: List<String>): List<TrackEntity>

    @Query(
        """
        SELECT
            CASE WHEN COUNT(*) > 0 AND MIN(title) = MAX(title)
                THEN MIN(title) END AS title,
            CASE WHEN COUNT(*) > 0 AND MIN(artist) = MAX(artist)
                THEN MIN(artist) END AS artist,
            CASE WHEN COUNT(*) > 0 AND MIN(album) = MAX(album)
                THEN MIN(album) END AS album,
            CASE WHEN COUNT(*) > 0 AND MIN(albumArtist) = MAX(albumArtist)
                THEN MIN(albumArtist) END AS albumArtist,
            CASE WHEN COUNT(genre) = COUNT(*) AND MIN(genre) = MAX(genre)
                THEN MIN(genre) END AS genre,
            CASE WHEN COUNT(year) = COUNT(*) AND MIN(year) = MAX(year)
                THEN MIN(year) END AS year
        FROM tracks
        WHERE id IN (:ids) AND deletedAt IS NULL
        """,
    )
    suspend fun getSharedBulkFields(ids: List<String>): SharedBulkFieldsRow

    @Upsert
    suspend fun upsert(track: TrackEntity)

    @Upsert
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query(
        "UPDATE tracks SET deletedAt = :deletedAt, updatedAt = :deletedAt, dirty = 1 " +
            "WHERE id = :id",
    )
    suspend fun markDeleted(id: String, deletedAt: Long)

    @Query(
        """
        SELECT t.*,
            EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
            (t.filePath = '') AS isMissing
        FROM tracks t
        WHERE t.deletedAt IS NULL
            AND (:genre IS NULL OR t.genre = :genre)
            AND (:format IS NULL OR t.format = :format)
            AND (
                :availability IS NULL
                OR (:availability = 0
                    AND t.filePath != ''
                    AND NOT EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id))
                OR (:availability = 1 AND t.filePath = '')
                OR (:availability = 2
                    AND EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id))
            )
        ORDER BY
            CASE WHEN :sort = 0 THEN t.title END COLLATE NOCASE ASC,
            CASE WHEN :sort = 1 THEN t.artist END COLLATE NOCASE ASC,
            CASE WHEN :sort = 1 THEN t.album END COLLATE NOCASE ASC,
            CASE WHEN :sort = 1 THEN t.discNo END ASC,
            CASE WHEN :sort = 1 THEN t.trackNo END ASC,
            CASE WHEN :sort = 2 THEN t.album END COLLATE NOCASE ASC,
            CASE WHEN :sort = 2 THEN t.discNo END ASC,
            CASE WHEN :sort = 2 THEN t.trackNo END ASC,
            CASE WHEN :sort = 3 THEN t.addedAt END DESC,
            CASE WHEN :sort = 4 THEN t.durationMs END DESC,
            t.title COLLATE NOCASE ASC,
            t.id ASC
        """,
    )
    fun pagingSource(
        sort: Int,
        genre: String?,
        format: String?,
        availability: Int?,
    ): PagingSource<Int, TrackRecord>

    @Query(
        """
        SELECT COALESCE(NULLIF(albumArtist, ''), artist) || '|' || album AS `key`,
            album AS title,
            COALESCE(NULLIF(albumArtist, ''), artist) AS albumArtist,
            MIN(year) AS year,
            MAX(artworkHash) AS artworkHash,
            COUNT(*) AS trackCount,
            COALESCE(SUM(durationMs), 0) AS totalDurationMs
        FROM tracks
        WHERE deletedAt IS NULL
        GROUP BY COALESCE(NULLIF(albumArtist, ''), artist), album
        ORDER BY album COLLATE NOCASE, albumArtist COLLATE NOCASE
        """,
    )
    fun observeAlbumSummaries(): Flow<List<AlbumSummaryRow>>

    @Query(
        """
        SELECT artist AS name,
            MAX(artworkHash) AS artworkHash,
            COUNT(DISTINCT COALESCE(NULLIF(albumArtist, ''), artist) || '|' || album)
                AS albumCount,
            COUNT(*) AS trackCount
        FROM tracks
        WHERE deletedAt IS NULL
        GROUP BY artist
        ORDER BY artist COLLATE NOCASE
        """,
    )
    fun observeArtistSummaries(): Flow<List<ArtistSummaryRow>>

    @Query(
        """
        SELECT genre AS name, COUNT(*) AS trackCount
        FROM tracks
        WHERE deletedAt IS NULL AND genre IS NOT NULL AND TRIM(genre) != ''
        GROUP BY genre
        ORDER BY genre COLLATE NOCASE
        """,
    )
    fun observeGenreSummaries(): Flow<List<GenreSummaryRow>>

    /**
     * Removes tracks locally, together with every row that only exists to point
     * at them. Sync tombstones arrive with Task 6.6; this is the device-only
     * delete used before the conflict inbox exists.
     */
    @Transaction
    suspend fun deleteTracks(ids: List<String>) {
        deletePlaylistItems(ids)
        deleteQueueItems(ids)
        deleteExclusions(ids)
        clearDeletedPlayerItem(ids)
        deleteRows(ids)
    }

    @Query("DELETE FROM playlist_items WHERE trackId IN (:ids)")
    suspend fun deletePlaylistItems(ids: List<String>)

    @Query("DELETE FROM queue_items WHERE trackId IN (:ids)")
    suspend fun deleteQueueItems(ids: List<String>)

    @Query("DELETE FROM exclusions WHERE trackId IN (:ids)")
    suspend fun deleteExclusions(ids: List<String>)

    @Query(
        "UPDATE player_state SET currentItemId = NULL, positionMs = 0 " +
            "WHERE currentItemId IN (:ids)",
    )
    suspend fun clearDeletedPlayerItem(ids: List<String>)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteRows(ids: List<String>)
}
