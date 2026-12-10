package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.entity.TrackEntity
import java.util.Locale

enum class AudioFormat(
    val wireValue: String,
    val extensions: Set<String>,
    val mimeType: String,
) {
    Mp3("mp3", setOf("mp3"), "audio/mpeg"),
    Flac("flac", setOf("flac"), "audio/flac"),
    M4a("m4a", setOf("m4a", "mp4"), "audio/mp4"),
    Ogg("ogg", setOf("ogg", "oga"), "audio/ogg"),
    Opus("opus", setOf("opus"), "audio/opus"),
    Wav("wav", setOf("wav", "wave"), "audio/wav");

    companion object {

        fun fromWire(value: String): AudioFormat? {
            val normalized = value.lowercase(Locale.ROOT)
            return entries.firstOrNull { it.wireValue == normalized }
        }

        fun fromFileName(name: String): AudioFormat? {
            val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (extension.isEmpty()) {
                return null
            }
            return entries.firstOrNull { extension in it.extensions }
        }
    }
}

enum class TrackAvailability {
    Downloaded,
    Missing,
    Excluded,
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val year: Int?,
    val trackNo: Int?,
    val discNo: Int?,
    val genre: String?,
    val composer: String?,
    val comment: String?,
    val durationMs: Long,
    val format: AudioFormat,
    val sampleRate: Int?,
    val channels: Int?,
    val bitRate: Int?,
    val relativePath: String,
    val filePath: String,
    val fileSize: Long,
    val blobHash: String,
    val artworkHash: String?,
    val addedAt: Long,
    val lastPlayedAt: Long?,
    val availability: TrackAvailability,
    /** False until the server has a copy, so removal cannot lose the only file. */
    val canExclude: Boolean = false,
    val favourite: Boolean = false,
)

fun TrackEntity.toTrack(
    availability: TrackAvailability = if (filePath.isBlank()) {
        TrackAvailability.Missing
    } else {
        TrackAvailability.Downloaded
    },
): Track = Track(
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
    format = AudioFormat.fromWire(format)
        ?: AudioFormat.fromFileName(relativePath)
        ?: AudioFormat.Mp3,
    sampleRate = sampleRate,
    channels = channels,
    bitRate = bitRate,
    relativePath = relativePath,
    filePath = filePath,
    fileSize = fileSize,
    blobHash = blobHash.orEmpty(),
    artworkHash = artworkHash,
    addedAt = addedAt,
    lastPlayedAt = lastPlayedAt,
    availability = availability,
    canExclude = (baseRevision ?: 0) > 0 && !dirty,
    favourite = favourite,
)
