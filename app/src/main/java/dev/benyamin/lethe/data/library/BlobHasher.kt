package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.util.sha256
import java.io.File
import javax.inject.Inject

/**
 * Hashes the bytes of a mirrored audio file. The canonical sync identity is
 * always the file content, never the path or the track ID.
 */
class BlobHasher @Inject constructor() {

    fun hash(file: File): String = sha256(file)
}
