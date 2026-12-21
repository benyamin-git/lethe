package dev.benyamin.lethe.data.db.dao

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import dev.benyamin.lethe.data.db.entity.PlaylistEntity

data class AlbumSummaryRow(
    @ColumnInfo(name = "key") val key: String,
    val title: String,
    val albumArtist: String,
    val year: Int?,
    val artworkHash: String?,
    val trackCount: Int,
    val totalDurationMs: Long,
)

data class ArtistSummaryRow(
    val name: String,
    val artworkHash: String?,
    val albumCount: Int,
    val trackCount: Int,
)

data class GenreSummaryRow(
    val name: String,
    val trackCount: Int,
)

/** Tag values shared by the whole selection; null where values differ or are absent. */
data class SharedBulkFieldsRow(
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
)

data class PlaylistSummaryRow(
    @Embedded val playlist: PlaylistEntity,
    val trackCount: Int,
    val totalDurationMs: Long,
    val artworkHashes: String?,
)
