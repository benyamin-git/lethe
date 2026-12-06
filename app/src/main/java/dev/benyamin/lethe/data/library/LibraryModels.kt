package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.dao.AlbumSummaryRow
import dev.benyamin.lethe.data.db.dao.ArtistSummaryRow
import dev.benyamin.lethe.data.db.dao.GenreSummaryRow
import dev.benyamin.lethe.data.db.dao.PlaylistSummaryRow
import dev.benyamin.lethe.data.db.dao.TrackRecord
import dev.benyamin.lethe.data.db.entity.FolderEntity

data class AlbumSummary(
    val key: String,
    val title: String,
    val albumArtist: String,
    val year: Int?,
    val artworkHash: String?,
    val trackCount: Int,
    val totalDurationMs: Long,
)

data class ArtistSummary(
    val name: String,
    val artworkHash: String?,
    val albumCount: Int,
    val trackCount: Int,
)

data class GenreSummary(
    val name: String,
    val trackCount: Int,
)

data class PlaylistSummary(
    val id: String,
    val name: String,
    val description: String?,
    val trackCount: Int,
    val totalDurationMs: Long,
    val coverHashes: List<String>,
    val updatedAt: Long,
)

data class FolderSummary(
    val path: String,
    val displayName: String,
    val trackCount: Int,
)

/** Matches the SQL album grouping key: album artist with a fallback to artist. */
fun albumKey(albumArtist: String, artist: String, album: String): String =
    "${albumArtist.ifEmpty { artist }}|$album"

fun TrackRecord.toTrack(): Track {
    val availability = when {
        isExcluded -> TrackAvailability.Excluded
        isMissing -> TrackAvailability.Missing
        else -> TrackAvailability.Downloaded
    }
    return track.toTrack(availability)
}

fun AlbumSummaryRow.toSummary(): AlbumSummary = AlbumSummary(
    key = key,
    title = title,
    albumArtist = albumArtist,
    year = year,
    artworkHash = artworkHash,
    trackCount = trackCount,
    totalDurationMs = totalDurationMs,
)

fun ArtistSummaryRow.toSummary(): ArtistSummary = ArtistSummary(
    name = name,
    artworkHash = artworkHash,
    albumCount = albumCount,
    trackCount = trackCount,
)

fun GenreSummaryRow.toSummary(): GenreSummary = GenreSummary(
    name = name,
    trackCount = trackCount,
)

fun PlaylistSummaryRow.toSummary(): PlaylistSummary = PlaylistSummary(
    id = playlist.id,
    name = playlist.name,
    description = playlist.description,
    trackCount = trackCount,
    totalDurationMs = totalDurationMs,
    coverHashes = artworkHashes
        ?.split(',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.distinct()
        ?.take(MAX_COVER_HASHES)
        .orEmpty(),
    updatedAt = playlist.updatedAt,
)

fun FolderEntity.toSummary(): FolderSummary = FolderSummary(
    path = path,
    displayName = displayName,
    trackCount = trackCount,
)

private const val MAX_COVER_HASHES = 4
