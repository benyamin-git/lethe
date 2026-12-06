package dev.benyamin.lethe.data.tags

import dev.benyamin.lethe.data.db.entity.TrackEntity

fun TrackEntity.toNativeTags(artwork: ByteArray?): NativeTags = NativeTags(
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    year = year?.toString(),
    track = trackNo?.toString(),
    disc = discNo?.toString(),
    genre = genre,
    composer = composer,
    comment = comment,
    artwork = artwork,
)

data class NativeTags(
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val year: String?,
    val track: String?,
    val disc: String?,
    val genre: String?,
    val composer: String?,
    val comment: String?,
    val artwork: ByteArray?,
    val durationMs: Long = 0L,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val bitRate: Int = 0,
)
