package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.tags.TrackTags
import dev.benyamin.lethe.util.trackIdForSha256
import java.io.File

data class ImportProgress(
    val copied: Int,
    val total: Int,
    val currentName: String,
)

data class ImportFailure(
    val documentUri: String,
    val reason: String,
)

data class ImportResult(
    val imported: Int,
    val skipped: Int,
    val failed: List<ImportFailure>,
)

/**
 * Builds a track row from a file already inside the library. Import and rescan
 * share the same tag fallbacks so a file discovered either way looks identical.
 */
internal fun trackFromFile(
    file: File,
    relativePath: String,
    hash: String,
    tags: TrackTags?,
    artworkHash: String?,
    now: Long,
): TrackEntity {
    val format = AudioFormat.fromFileName(file.name)
        ?: error("Unsupported audio format: ${file.name}")
    val artist = tags?.artist?.takeIf { it.isNotBlank() } ?: UNKNOWN_ARTIST
    val album = tags?.album?.takeIf { it.isNotBlank() } ?: parentFolderName(relativePath)
    return TrackEntity(
        id = trackIdForSha256(hash),
        title = tags?.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
        artist = artist,
        album = album,
        albumArtist = tags?.albumArtist?.takeIf { it.isNotBlank() } ?: artist,
        year = parseYear(tags?.year),
        trackNo = parseNumber(tags?.track),
        discNo = parseNumber(tags?.disc),
        genre = tags?.genre?.takeIf { it.isNotBlank() },
        composer = tags?.composer?.takeIf { it.isNotBlank() },
        comment = tags?.comment?.takeIf { it.isNotBlank() },
        durationMs = tags?.durationMs ?: 0L,
        format = format.wireValue,
        sampleRate = tags?.sampleRate,
        channels = tags?.channels,
        bitRate = tags?.bitRate,
        relativePath = relativePath,
        filePath = file.absolutePath,
        fileSize = file.length(),
        blobHash = hash,
        artworkHash = artworkHash,
        importedAt = now,
        addedAt = now,
        updatedAt = now,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )
}

private fun parentFolderName(relativePath: String): String {
    val parent = relativePath.substringBeforeLast('/', "")
    return parent.substringAfterLast('/').ifBlank { UNKNOWN_ALBUM }
}

private fun parseYear(value: String?): Int? {
    val text = value?.trim()?.take(4) ?: return null
    return text.toIntOrNull()?.takeIf { it in 1..9999 }
}

private fun parseNumber(value: String?): Int? = value
    ?.trim()
    ?.substringBefore('/')
    ?.trim()
    ?.toIntOrNull()
    ?.takeIf { it > 0 }

private const val UNKNOWN_ARTIST = "Unknown Artist"
private const val UNKNOWN_ALBUM = "Unknown Album"
