package dev.benyamin.lethe.data.tags

import dev.benyamin.lethe.data.db.dao.BlobTrashDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.BlobHasher
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.util.Clock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface TagWriteResult {
    data class Success(val trackId: String, val newHash: String) : TagWriteResult
    data class Failure(val trackId: String, val reason: String) : TagWriteResult
}

/** The one call the writer needs from the native tag layer. */
fun interface TagFileWriter {
    fun write(file: File, tags: NativeTags): Boolean
}

class TagLibFileWriter @Inject constructor() : TagFileWriter {

    override fun write(file: File, tags: NativeTags): Boolean =
        TagLibBridge.write(file.absolutePath, tags)
}

/**
 * Rewrites one mirrored file from the current database row, then makes the new
 * bytes canonical. The track ID survives the rewrite; the blob hash changes and
 * the previous hash is queued for server trash.
 */
@Singleton
class TagWriter @Inject constructor(
    private val trackDao: TrackDao,
    private val blobTrashDao: BlobTrashDao,
    private val storage: LibraryStorage,
    private val blobHasher: BlobHasher,
    private val clock: Clock,
    private val fileWriter: TagFileWriter,
) {

    suspend fun write(trackId: String): TagWriteResult = withContext(Dispatchers.IO) {
        runCatching { writeInternal(trackId) }
            .getOrElse { TagWriteResult.Failure(trackId, "Tag write failed") }
    }

    private suspend fun writeInternal(trackId: String): TagWriteResult {
        val entity = trackDao.getById(trackId)
            ?: return TagWriteResult.Failure(trackId, "Track not found")
        val file = storage.fileFor(entity.relativePath)
        if (!file.isFile) {
            return TagWriteResult.Failure(trackId, "File not found")
        }

        val written = fileWriter.write(file, entity.toNativeTags())
        if (!written) {
            return TagWriteResult.Failure(trackId, "Tag write failed")
        }

        val newHash = blobHasher.hash(file)
        val now = clock.now()
        val oldHash = entity.blobHash
        if (oldHash != null && oldHash != newHash) {
            blobTrashDao.insert(
                BlobTrashEntity(
                    hash = oldHash,
                    reason = BlobTrashReason.TagRewrite,
                    createdAt = now,
                    published = false,
                ),
            )
        }
        trackDao.upsert(
            entity.copy(
                blobHash = newHash,
                fileSize = file.length(),
                updatedAt = now,
                dirty = true,
            ),
        )
        return TagWriteResult.Success(trackId, newHash)
    }

    private fun TrackEntity.toNativeTags(): NativeTags {
        val artwork = artworkHash?.let { hash ->
            storage.artworkFile(hash).takeIf { file -> file.isFile }?.readBytes()
        }
        return NativeTags(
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
    }
}
