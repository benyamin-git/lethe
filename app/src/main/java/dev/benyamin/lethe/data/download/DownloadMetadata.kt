package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.tags.NativeTags

data class DownloadTrackMetadata(
    val youtubeId: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val trackNo: Int?,
    val year: Int?,
)

fun downloadTrackMetadata(
    kind: PreviewKind,
    playlistTitle: String?,
    channel: String,
    entryTitle: String,
    entryArtist: String?,
    playlistIndex: Int?,
    uploadYear: Int?,
    youtubeId: String,
): DownloadTrackMetadata {
    val artist = entryArtist?.takeIf { it.isNotBlank() } ?: channel
    val album = if (kind == PreviewKind.Playlist) {
        playlistTitle?.takeIf { it.isNotBlank() } ?: channel
    } else {
        channel
    }
    return DownloadTrackMetadata(
        youtubeId = youtubeId,
        title = entryTitle,
        artist = artist,
        album = album,
        albumArtist = channel,
        trackNo = if (kind == PreviewKind.Playlist) playlistIndex else null,
        year = uploadYear,
    )
}

fun DownloadTrackMetadata.toNativeTags(artwork: ByteArray?): NativeTags = NativeTags(
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    year = year?.toString(),
    track = trackNo?.toString(),
    disc = null,
    genre = null,
    composer = null,
    comment = null,
    artwork = artwork,
)
