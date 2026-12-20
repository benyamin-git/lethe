package dev.benyamin.lethe.data

import dev.benyamin.lethe.data.db.dao.PlaylistSummaryRow
import dev.benyamin.lethe.data.db.dao.TrackRecord
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity

fun trackEntity(
    id: String = "track-1",
    title: String = "Song",
    artist: String = "Artist",
    album: String = "Album",
    albumArtist: String = artist,
    genre: String? = "Rock",
    format: String = "flac",
    filePath: String = "/music/$id.flac",
    addedAt: Long = 1_000L,
    durationMs: Long = 180_000L,
    artworkHash: String? = null,
    youtubeId: String? = null,
): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    year = 2026,
    trackNo = 1,
    discNo = 1,
    genre = genre,
    composer = null,
    comment = null,
    durationMs = durationMs,
    format = format,
    sampleRate = 44_100,
    channels = 2,
    bitRate = 320_000,
    relativePath = "Root/$id.flac",
    filePath = filePath,
    fileSize = 1_000L,
    blobHash = "blob-$id",
    artworkHash = artworkHash,
    importedAt = addedAt,
    addedAt = addedAt,
    updatedAt = addedAt,
    lastPlayedAt = null,
    baseRevision = null,
    dirty = true,
    deletedAt = null,
    youtubeId = youtubeId,
)

fun trackRecord(
    track: TrackEntity = trackEntity(),
    excluded: Boolean = false,
    missing: Boolean = false,
): TrackRecord = TrackRecord(
    track = track,
    isExcluded = excluded,
    isMissing = missing,
)

fun playlistSummaryRow(
    id: String = "playlist-1",
    name: String = "Mix",
    artworkHashes: String? = "a,b,c,d,e",
): PlaylistSummaryRow = PlaylistSummaryRow(
    playlist = PlaylistEntity(
        id = id,
        name = name,
        description = "Description",
        createdAt = 1_000L,
        updatedAt = 2_000L,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    ),
    trackCount = 5,
    totalDurationMs = 900_000L,
    artworkHashes = artworkHashes,
)
