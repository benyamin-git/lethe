package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity

/**
 * Applies a server track payload without ever pointing a row at a file that is
 * not on disk yet. When the canonical blob differs from the local file, the
 * current hash and path stay active and the incoming hash is parked in
 * [TrackEntity.downloadHash] until the transfer verifies the replacement.
 */
internal fun TrackEntity.applyRemoteTrack(
    payload: TrackPayload,
    revision: Long,
    now: Long,
): TrackEntity {
    val hasLocalFile = filePath.isNotBlank()
    val pendingDownload = hasLocalFile && payload.blobHash != blobHash
    return copy(
        title = payload.title,
        artist = payload.artist,
        album = payload.album,
        albumArtist = payload.albumArtist,
        year = payload.year,
        trackNo = payload.trackNo,
        discNo = payload.discNo,
        genre = payload.genre,
        composer = payload.composer,
        comment = payload.comment,
        durationMs = payload.durationMs,
        format = payload.format,
        sampleRate = payload.sampleRate,
        channels = payload.channels,
        bitRate = payload.bitRate,
        relativePath = if (hasLocalFile) relativePath else payload.relativePath,
        fileSize = if (pendingDownload) fileSize else payload.fileSize,
        blobHash = if (pendingDownload) blobHash else payload.blobHash,
        artworkHash = payload.artworkHash,
        favourite = payload.favourite,
        youtubeId = payload.youtubeId,
        updatedAt = now,
        baseRevision = revision,
        dirty = false,
        deletedAt = null,
        downloadHash = if (pendingDownload) payload.blobHash else null,
    )
}

/** Inserts a server record whose audio has not been mirrored onto this device. */
internal fun TrackPayload.toTrackEntity(id: String, revision: Long, now: Long): TrackEntity =
    TrackEntity(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        year = year,
        trackNo = trackNo,
        discNo = discNo,
        genre = genre,
        composer = composer,
        comment = comment,
        durationMs = durationMs,
        format = format,
        sampleRate = sampleRate,
        channels = channels,
        bitRate = bitRate,
        relativePath = relativePath,
        filePath = "",
        fileSize = fileSize,
        blobHash = blobHash,
        artworkHash = artworkHash,
        favourite = favourite,
        youtubeId = youtubeId,
        importedAt = now,
        addedAt = now,
        updatedAt = now,
        lastPlayedAt = null,
        baseRevision = revision,
        dirty = false,
        deletedAt = null,
        downloadHash = null,
    )

internal fun PlaylistPayload.toItemEntities(
    playlistId: String,
    existing: Map<String, PlaylistItemEntity>,
    now: Long,
): List<PlaylistItemEntity> = items.map { item ->
    PlaylistItemEntity(
        id = item.id,
        playlistId = playlistId,
        trackId = item.trackId,
        position = item.position,
        addedAt = existing[item.id]?.addedAt ?: now,
    )
}
