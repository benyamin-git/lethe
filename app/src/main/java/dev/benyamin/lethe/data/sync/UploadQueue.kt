package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.LibraryStorage
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One local blob waiting for its content-addressed bytes to reach the server. */
data class UploadRequest(
    val trackId: String,
    val hash: String,
    val size: Long,
    val kind: BlobKind = BlobKind.Audio,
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
 * needs one blob on the server. Artwork is uploaded best-effort: a missing
 * cover never holds back the metadata row, but it is still attempted before
 * the row is pushed so other devices can mirror it.
 */
@Singleton
class UploadQueue @Inject constructor(
    private val trackDao: TrackDao,
    private val exclusionDao: ExclusionDao,
    private val storage: LibraryStorage,
    private val uploader: BlobUploader,
) {

    private val requested = MutableStateFlow<List<String>>(emptyList())
    private val _transfers = MutableStateFlow(TransferActivity())
    val transfers: StateFlow<TransferActivity> = _transfers.asStateFlow()
    private val mutex = Mutex()

    fun enqueue(trackId: String) {
        requested.update { ids ->
            if (trackId in ids) ids else ids + trackId
        }
    }

    fun observe(): Flow<List<UploadRequest>> = combine(
        trackDao.observeDirty(),
        exclusionDao.observeAll(),
    ) { tracks, exclusions ->
        val excluded = exclusions.map { exclusion -> exclusion.trackId }.toSet()
        tracks.asSequence()
            .filter { track -> track.deletedAt == null && track.id !in excluded }
            .flatMap { track ->
                val audio = track.blobHash?.let { hash ->
                    sequenceOf(
                        UploadRequest(
                            trackId = track.id,
                            hash = hash,
                            size = track.fileSize,
                            kind = BlobKind.Audio,
                        ),
                    )
                } ?: emptySequence()
                val artwork = track.artworkHash?.let { hash ->
                    sequenceOf(
                        UploadRequest(
                            trackId = track.id,
                            hash = hash,
                            size = storage.artworkFile(hash).length(),
                            kind = BlobKind.Artwork,
                        ),
                    )
                } ?: emptySequence()
                audio + artwork
            }
            .distinctBy { request -> request.hash }
            .toList()
    }

    /**
     * Uploads every dirty blob once, in enqueue order first. A failed audio
     * hash is returned as blocked so the caller can hold back that track
     * mutation; the track itself stays dirty and is retried on the next pass.
     */
    suspend fun drain(
        allowTransfers: Boolean = true,
        onStart: suspend (files: Int, bytes: Long) -> Unit = { _, _ -> },
        onProgress: suspend (filesDone: Int, bytesDone: Long) -> Unit = { _, _ -> },
    ): UploadDrainResult = mutex.withLock {
        val requestedIds = requested.value
        requested.value = emptyList()
        val order = requestedIds.withIndex().associate { (index, id) -> id to index }
        // Excluded rows are intentionally absent from this device; uploading
        // their blobs would only block the next push, so they wait for restore.
        val excluded = exclusionDao.getAll().map { exclusion -> exclusion.trackId }.toSet()

        val pending = LinkedHashMap<String, PendingUpload>()
        trackDao.getDirty()
            .filter { track -> track.deletedAt == null && track.id !in excluded }
            .sortedBy { track -> order[track.id] ?: Int.MAX_VALUE }
            .forEach { track ->
                track.blobHash?.let { hash ->
                    pending.putIfAbsent(
                        hash,
                        PendingUpload(
                            hash = hash,
                            kind = BlobKind.Audio,
                            file = storage.fileFor(track.relativePath).takeIf { file -> file.isFile },
                            trackId = track.id,
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                        ),
                    )
                }
                track.artworkHash?.let { hash ->
                    val file = storage.artworkFile(hash).takeIf { artwork -> artwork.isFile }
                    if (file != null) {
                        pending.putIfAbsent(
                            hash,
                            PendingUpload(
                                hash = hash,
                                kind = BlobKind.Artwork,
                                file = file,
                                trackId = track.id,
                                title = track.title,
                                artist = track.artist,
                                album = track.album,
                            ),
                        )
                    }
                }
            }

        val audioHashes = pending.values
            .filter { item -> item.kind == BlobKind.Audio }
            .map { item -> item.hash }
            .toSet()
        val uploadable = pending.values.filter { item -> item.file != null }
        val totalBytes = uploadable.sumOf { item -> item.file?.length() ?: 0L }
        onStart(uploadable.size, totalBytes)
        if (!allowTransfers) {
            // The network policy is blocking byte movement. Keep every audio
            // row dirty and tell the caller which tracks must not be pushed
            // without their blob; partial files stay on disk untouched.
            _transfers.value = TransferActivity()
            return UploadDrainResult(uploaded = emptySet(), blocked = audioHashes)
        }
        _transfers.value = TransferActivity(
            running = uploadable.isNotEmpty(),
            filesTotal = uploadable.size,
            bytesTotal = totalBytes,
        )

        fun addActive(item: PendingUpload, file: File) {
            _transfers.update { current ->
                current.copy(
                    active = current.active + ActiveTransfer(
                        key = item.hash,
                        hash = item.hash,
                        kind = item.kind,
                        title = item.title,
                        artist = item.artist,
                        album = item.album,
                        trackId = item.trackId,
                        bytesTotal = file.length(),
                    ),
                )
            }
        }

        fun updateActive(hash: String, done: Long, fileTotal: Long) {
            _transfers.update { current ->
                val index = current.active.indexOfFirst { transfer -> transfer.key == hash }
                if (index < 0) {
                    return@update current
                }
                val old = current.active[index]
                val updated = old.copy(
                    bytesDone = done.coerceAtLeast(0L),
                    bytesTotal = fileTotal.coerceAtLeast(0L),
                )
                current.copy(
                    active = current.active.toMutableList().also { it[index] = updated },
                    bytesDone = (current.bytesDone + updated.bytesDone - old.bytesDone)
                        .coerceAtLeast(0L),
                )
            }
        }

        fun finishActive(hash: String, size: Long, success: Boolean) {
            _transfers.update { current ->
                val item = current.active.firstOrNull { transfer -> transfer.key == hash }
                val active = current.active.filterNot { transfer -> transfer.key == hash }
                current.copy(
                    active = active,
                    filesDone = current.filesDone + 1,
                    filesFailed = current.filesFailed + if (success) 0 else 1,
                    bytesDone = (current.bytesDone - (item?.bytesDone ?: 0L) +
                        if (success) size else 0L).coerceAtLeast(0L),
                )
            }
        }

        val uploaded = mutableSetOf<String>()
        val blocked = mutableSetOf<String>()
        var stopped = false
        var filesDone = 0
        var bytesDone = 0L
        try {
            for (item in pending.values) {
                if (stopped) {
                    if (item.kind == BlobKind.Audio) {
                        blocked += item.hash
                    }
                    continue
                }
                val file = item.file
                if (file == null) {
                    if (item.kind == BlobKind.Audio) {
                        blocked += item.hash
                    }
                    continue
                }
                addActive(item, file)
                var lastPercent = -2
                val result = uploader.upload(item.hash, file) { done, fileTotal ->
                    val percent = if (fileTotal > 0) {
                        ((done * 100) / fileTotal).toInt().coerceIn(0, 100)
                    } else {
                        -1
                    }
                    if (percent != lastPercent || done >= fileTotal) {
                        lastPercent = percent
                        updateActive(item.hash, done, fileTotal)
                    }
                }
                when (result) {
                    is TransferResult.Success -> {
                        uploaded += item.hash
                        bytesDone += file.length()
                        finishActive(item.hash, file.length(), success = true)
                    }
                    is TransferResult.Failure -> {
                        if (item.kind == BlobKind.Audio) {
                            blocked += item.hash
                        }
                        stopped = result.error == SyncError.Offline ||
                            result.error == SyncError.TokenRevoked
                        finishActive(item.hash, 0L, success = false)
                        val failure = TransferFailure(
                            key = "${item.kind.name}:${item.hash}:${item.trackId}",
                            hash = item.hash,
                            kind = item.kind,
                            title = item.title,
                            artist = item.artist,
                            album = item.album,
                            trackId = item.trackId,
                            error = result.error,
                        )
                        _transfers.update { current ->
                            current.copy(
                                failed = current.failed.filterNot { it.key == failure.key } + failure,
                            )
                        }
                    }
                }
                filesDone++
                onProgress(filesDone, bytesDone)
            }
        } finally {
            _transfers.update { current ->
                if (current.running || current.active.isNotEmpty()) {
                    current.copy(running = false, active = emptyList())
                } else {
                    current
                }
            }
        }
        return UploadDrainResult(uploaded = uploaded, blocked = blocked)
    }

    private data class PendingUpload(
        val hash: String,
        val kind: BlobKind,
        val file: File?,
        val trackId: String,
        val title: String,
        val artist: String,
        val album: String,
    )
}
