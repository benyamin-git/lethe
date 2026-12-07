package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryStorage
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One local audio file waiting for its content-addressed blob to reach the server. */
data class UploadRequest(
    val trackId: String,
    val hash: String,
    val size: Long,
)

data class UploadDrainResult(
    val uploaded: Set<String>,
    val blocked: Set<String>,
)

/** The upload half of [BlobTransferClient], kept small so queue tests need no network. */
fun interface BlobUploader {
    suspend fun upload(
        hash: String,
        file: File,
        onProgress: (Long, Long) -> Unit,
    ): TransferResult
}

/**
 * Publishes local blobs before their track rows are pushed. The queue is
 * derived from dirty tracks rather than a duplicate list, so a process death
 * between import and sync cannot lose an upload. [enqueue] only records the
 * order the caller cares about; [drain] still discovers every dirty blob.
 *
 * Duplicate hashes collapse to one request because identical content only
 * needs one blob on the server.
 */
@Singleton
class UploadQueue @Inject constructor(
    private val trackDao: TrackDao,
    private val storage: LibraryStorage,
    private val uploader: BlobUploader,
) {

    private val requested = MutableStateFlow<List<String>>(emptyList())
    private val mutex = Mutex()

    fun enqueue(trackId: String) {
        requested.update { ids ->
            if (trackId in ids) ids else ids + trackId
        }
    }

    fun observe(): Flow<List<UploadRequest>> = trackDao.observeDirty().map { tracks ->
        tracks.asSequence()
            .filter { track -> track.deletedAt == null }
            .mapNotNull { track ->
                val hash = track.blobHash ?: return@mapNotNull null
                UploadRequest(trackId = track.id, hash = hash, size = track.fileSize)
            }
            .distinctBy { request -> request.hash }
            .toList()
    }

    /**
     * Uploads every dirty blob once, in enqueue order first. A failed hash is
     * returned as blocked so the caller can hold back that track mutation; the
     * track itself stays dirty and is retried on the next pass.
     */
    suspend fun drain(): UploadDrainResult = mutex.withLock {
        val requestedIds = requested.value
        requested.value = emptyList()
        val order = requestedIds.withIndex().associate { (index, id) -> id to index }

        val tracksByHash = LinkedHashMap<String, MutableList<TrackEntity>>()
        trackDao.getDirty()
            .filter { track -> track.deletedAt == null && track.blobHash != null }
            .sortedBy { track -> order[track.id] ?: Int.MAX_VALUE }
            .forEach { track ->
                tracksByHash
                    .getOrPut(track.blobHash!!) { mutableListOf() }
                    .add(track)
            }

        val uploaded = mutableSetOf<String>()
        val blocked = mutableSetOf<String>()
        var stopped = false
        for ((hash, tracks) in tracksByHash) {
            if (stopped) {
                blocked += hash
                continue
            }
            val file = tracks.firstNotNullOfOrNull { track ->
                storage.fileFor(track.relativePath).takeIf { file -> file.isFile }
            }
            if (file == null) {
                blocked += hash
                continue
            }
            when (val result = uploader.upload(hash, file) { _, _ -> }) {
                is TransferResult.Success -> uploaded += hash
                is TransferResult.Failure -> {
                    blocked += hash
                    stopped = result.error == SyncError.Offline ||
                        result.error == SyncError.TokenRevoked
                }
            }
        }
        UploadDrainResult(uploaded = uploaded, blocked = blocked)
    }
}
