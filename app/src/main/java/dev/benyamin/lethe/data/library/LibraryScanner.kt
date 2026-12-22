package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.util.Clock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class RescanResult(
    val added: Int,
    val updated: Int,
    val missing: Int,
)

/**
 * Reconciles the mirrored music directory with the database. New files are
 * inserted, changed files re-point their row at the new bytes, and missing
 * files are flagged without deleting anything.
 */
@Singleton
class LibraryScanner @Inject constructor(
    private val storage: LibraryStorage,
    private val trackDao: TrackDao,
    private val tagReader: TagReader,
    private val artworkRepository: ArtworkRepository,
    private val blobHasher: BlobHasher,
    private val folderIndexer: FolderIndexer,
    private val exclusionDao: ExclusionDao,
    private val clock: Clock,
) {

    private val mutex = Mutex()

    suspend fun rescan(): RescanResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            scan()
        }
    }

    private suspend fun scan(): RescanResult {
        val active = trackDao.observeAll().first()
        val excluded = exclusionDao.getAll().map { exclusion -> exclusion.trackId }.toSet()
        val byPath = active.associateBy { it.relativePath }.toMutableMap()
        val byHash = active
            .mapNotNull { track -> track.blobHash?.let { hash -> hash to track } }
            .toMap()
            .toMutableMap()
        val seen = mutableSetOf<String>()
        var added = 0
        var updated = 0
        val now = clock.now()

        files().forEach { file ->
            val relativePath = file.relativeTo(storage.musicDir).invariantSeparatorsPath
            val hash = blobHasher.hash(file)
            val existing = byPath[relativePath]

            if (existing != null) {
                seen += existing.id
                if (existing.blobHash != hash ||
                    existing.filePath != file.absolutePath ||
                    existing.fileSize != file.length()
                ) {
                    existing.blobHash?.let { oldHash ->
                        if (byHash[oldHash]?.id == existing.id) {
                            byHash.remove(oldHash)
                        }
                    }
                    val current = existing.copy(
                        filePath = file.absolutePath,
                        fileSize = file.length(),
                        blobHash = hash,
                        updatedAt = now,
                        dirty = true,
                    )
                    trackDao.upsert(current)
                    byPath[relativePath] = current
                    byHash[hash] = current
                    updated++
                }
                return@forEach
            }

            val duplicate = byHash[hash]
            if (duplicate != null) {
                if (duplicate.filePath.isNotBlank() &&
                    storage.fileFor(duplicate.relativePath).isFile
                ) {
                    // Identical bytes already live elsewhere in the library.
                    return@forEach
                }
                seen += duplicate.id
                val moved = duplicate.copy(
                    relativePath = relativePath,
                    filePath = file.absolutePath,
                    fileSize = file.length(),
                    blobHash = hash,
                    updatedAt = now,
                    dirty = true,
                )
                trackDao.upsert(moved)
                byPath[relativePath] = moved
                byHash[hash] = moved
                updated++
                return@forEach
            }

            val tags = runCatching { tagReader.read(file) }.getOrNull()
            val track: TrackEntity = trackFromFile(
                file = file,
                relativePath = relativePath,
                hash = hash,
                tags = tags,
                artworkHash = artworkRepository.importOrNull(tags?.artwork),
                now = now,
            )
            trackDao.upsert(track)
            byPath[relativePath] = track
            byHash[hash] = track
            seen += track.id
            added++
        }

        val missing = active
            .filter { track -> track.id !in seen && track.filePath.isNotBlank() && track.id !in excluded }
        missing.forEach { track ->
            trackDao.upsert(
                track.copy(filePath = "", updatedAt = now, dirty = true),
            )
        }

        folderIndexer.rebuild()

        return RescanResult(
            added = added,
            updated = updated,
            missing = active.count { track -> track.id !in seen && track.id !in excluded },
        )
    }

    private fun files(): List<File> = storage.musicDir
        .walkTopDown()
        .filter { file ->
            file.isFile &&
                !file.name.startsWith(".") &&
                AudioFormat.fromFileName(file.name) != null
        }
        .toList()
}
