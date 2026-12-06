package dev.benyamin.lethe.data.tags

/** Accepts embedded artwork as JPEG or PNG, up to 10 MB. */
const val MAX_ARTWORK_BYTES: Int = 10 * 1024 * 1024

private val JPEG_SIGNATURE = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
private val PNG_SIGNATURE = byteArrayOf(
    0x89.toByte(),
    0x50,
    0x4E,
    0x47,
    0x0D,
    0x0A,
    0x1A,
    0x0A,
)

/**
 * Checks size and magic bytes rather than trusting a file extension. Used by
 * the editor before saving and by the repository before writing a blob.
 */
fun validateArtwork(bytes: ByteArray): Result<Unit> {
    if (bytes.isEmpty()) {
        return Result.failure(IllegalArgumentException("Artwork is empty"))
    }
    if (bytes.size > MAX_ARTWORK_BYTES) {
        return Result.failure(IllegalArgumentException("Artwork exceeds 10 MB"))
    }
    val isJpeg = bytes.startsWith(JPEG_SIGNATURE)
    val isPng = bytes.startsWith(PNG_SIGNATURE)
    if (!isJpeg && !isPng) {
        return Result.failure(IllegalArgumentException("Artwork must be JPEG or PNG"))
    }
    return Result.success(Unit)
}

private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
    if (size < prefix.size) {
        return false
    }
    for (index in prefix.indices) {
        if (this[index] != prefix[index]) {
            return false
        }
    }
    return true
}
