package dev.benyamin.lethe.data.artwork

import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.Track
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Owns content-addressed artwork under `files/artwork/<sha256>`. Files are
 * immutable, so an existing hash never needs to be rewritten.
 */
@Singleton
class ArtworkRepository @Inject constructor(
    private val storage: LibraryStorage,
    private val processor: ArtworkProcessor,
) {

    fun file(hash: String): File = storage.artworkFile(hash)

    suspend fun import(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        val hash = processor.process(bytes).getOrThrow()
        val target = file(hash)
        if (!target.isFile || target.length() != bytes.size.toLong()) {
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        hash
    }

    suspend fun read(hash: String): ByteArray? = withContext(Dispatchers.IO) {
        file(hash).takeIf { it.isFile }?.readBytes()
    }

    suspend fun importOrNull(bytes: ByteArray?): String? =
        bytes?.takeIf { it.isNotEmpty() }?.let { runCatching { import(it) }.getOrNull() }
}

/**
 * Picks the artwork used to represent an album: the most common non-null hash,
 * with the first encountered hash breaking ties. Albums with no art return null.
 */
fun albumArtwork(tracks: List<Track>): String? {
    val hashes = tracks.mapNotNull { track -> track.artworkHash }
    if (hashes.isEmpty()) {
        return null
    }
    val counts = hashes.groupingBy { hash -> hash }.eachCount()
    val mostCommon = counts.values.max()
    return hashes.first { hash -> counts[hash] == mostCommon }
}
