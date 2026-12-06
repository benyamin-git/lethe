package dev.benyamin.lethe.data.artwork

import dev.benyamin.lethe.data.tags.validateArtwork
import dev.benyamin.lethe.util.sha256
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Validates artwork bytes and derives their content address. Artwork is stored
 * exactly as imported, so the hash is stable for identical bytes.
 */
@Singleton
class ArtworkProcessor @Inject constructor() {

    fun process(bytes: ByteArray): Result<String> =
        validateArtwork(bytes).map { sha256(bytes) }
}
