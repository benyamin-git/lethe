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

data class PlaylistSummaryRow(
    @Embedded val playlist: PlaylistEntity,
    val trackCount: Int,
    val totalDurationMs: Long,
    val artworkHashes: String?,
)
