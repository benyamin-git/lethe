package dev.benyamin.lethe.data.tags

import java.io.File

data class TrackTags(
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
    val durationMs: Long,
    val sampleRate: Int?,
    val channels: Int?,
    val bitRate: Int?,
)

fun interface TagReader {
    fun read(file: File): TrackTags?
}
