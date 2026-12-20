package dev.benyamin.lethe.data.library

import android.content.Context
import android.os.Environment
import java.io.File

object LibraryPaths {

    private const val MAX_SEGMENT_LENGTH = 120
    private const val ILLEGAL_CHARACTERS = "\\/:*?\"<>|"

    fun musicDir(context: Context): File {
        val external = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
        val base = external ?: File(context.filesDir, "music")
        return File(base, "library")
    }

    fun artworkDir(context: Context): File = File(context.filesDir, "artwork")

    /**
     * Builds the path stored in `relativePath`, relative to the library root.
     * [documentPath] is the path of a document below the picked import root.
     */
    fun libraryRelativePath(rootName: String, documentPath: String): String {
        val root = sanitizeSegment(rootName)
        val relative = documentPath.split('/')
            .asSequence()
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/") { sanitizeSegment(it) }
        return if (relative.isEmpty()) root else "$root/$relative"
    }

    fun sanitizeSegment(segment: String): String {
        val sanitized = buildString {
            segment.trim().forEach { character ->
                append(
                    when {
                        character.isISOControl() -> '_'
                        character in ILLEGAL_CHARACTERS -> '_'
                        else -> character
                    },
                )
            }
        }
        return sanitized
            .take(MAX_SEGMENT_LENGTH)
            .trim()
            .trimEnd('.', ' ')
            .ifBlank { "_" }
    }
}

/** Appends a short hash suffix until the library path does not exist yet. */
internal fun uniqueRelativePath(
    storage: LibraryStorage,
    relativePath: String,
    hash: String,
): String {
    val slash = relativePath.lastIndexOf('/')
    val dot = relativePath.lastIndexOf('.')
    val hasExtension = dot > slash + 1
    val stem = if (hasExtension) relativePath.substring(0, dot) else relativePath
    val extension = if (hasExtension) relativePath.substring(dot) else ""
    val suffix = hash.take(8)

    var candidate = "$stem ($suffix)$extension"
    var counter = 2
    while (storage.fileFor(candidate).exists()) {
        candidate = "$stem ($suffix-$counter)$extension"
        counter++
    }
    return candidate
}
