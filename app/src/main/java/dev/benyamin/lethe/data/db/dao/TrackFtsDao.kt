package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query

@Dao
interface TrackFtsDao {

    @Query(
        """
        SELECT t.*,
            EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
            (t.filePath = '') AS isMissing
        FROM tracks t
        JOIN tracks_fts ON tracks_fts.rowid = t.rowid
        WHERE tracks_fts MATCH :matchQuery
            AND t.deletedAt IS NULL
        ORDER BY
            CASE
                WHEN t.title LIKE :startsWith ESCAPE '\' THEN 0
                WHEN t.title LIKE :contains ESCAPE '\' THEN 1
                ELSE 2
            END,
            t.title COLLATE NOCASE,
            t.artist COLLATE NOCASE
        LIMIT :limit
        """,
    )
    suspend fun searchSongs(
        matchQuery: String,
        startsWith: String,
        contains: String,
        limit: Int,
    ): List<TrackRecord>

    @Query(
        """
        SELECT COALESCE(NULLIF(t.albumArtist, ''), t.artist) || '|' || t.album AS `key`,
            t.album AS title,
            COALESCE(NULLIF(t.albumArtist, ''), t.artist) AS albumArtist,
            MIN(t.year) AS year,
            MAX(t.artworkHash) AS artworkHash,
            COUNT(*) AS trackCount,
            COALESCE(SUM(t.durationMs), 0) AS totalDurationMs
        FROM tracks t
        JOIN tracks_fts ON tracks_fts.rowid = t.rowid
        WHERE tracks_fts MATCH :matchQuery AND t.deletedAt IS NULL
        GROUP BY COALESCE(NULLIF(t.albumArtist, ''), t.artist), t.album
        ORDER BY t.album COLLATE NOCASE, albumArtist COLLATE NOCASE
        LIMIT :limit
        """,
    )
    suspend fun searchAlbums(matchQuery: String, limit: Int): List<AlbumSummaryRow>

    @Query(
        """
        SELECT t.artist AS name,
            MAX(t.artworkHash) AS artworkHash,
            COUNT(DISTINCT COALESCE(NULLIF(t.albumArtist, ''), t.artist) || '|' || t.album)
                AS albumCount,
            COUNT(*) AS trackCount
        FROM tracks t
        JOIN tracks_fts ON tracks_fts.rowid = t.rowid
        WHERE tracks_fts MATCH :matchQuery AND t.deletedAt IS NULL
        GROUP BY t.artist
        ORDER BY t.artist COLLATE NOCASE
        LIMIT :limit
        """,
    )
    suspend fun searchArtists(matchQuery: String, limit: Int): List<ArtistSummaryRow>

    @Query(
        """
        SELECT t.genre AS name, COUNT(*) AS trackCount
        FROM tracks t
        JOIN tracks_fts ON tracks_fts.rowid = t.rowid
        WHERE tracks_fts MATCH :matchQuery
            AND t.deletedAt IS NULL
            AND t.genre IS NOT NULL
            AND TRIM(t.genre) != ''
        GROUP BY t.genre
        ORDER BY t.genre COLLATE NOCASE
        LIMIT :limit
        """,
    )
    suspend fun searchGenres(matchQuery: String, limit: Int): List<GenreSummaryRow>
}
