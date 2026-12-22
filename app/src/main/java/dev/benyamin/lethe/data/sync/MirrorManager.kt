package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryPaths
import dev.benyamin.lethe.data.library.LibraryStorage
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Keeps the mirror idle when no server has been configured on this device. */
fun interface MirrorGate {
    suspend fun enabled(): Boolean
}

/**
 * Keeps a full copy of the server library on this device. A plan only looks at
 * local state: audio is identified by its canonical hash, artwork by hash, and
 * excluded tracks are never pulled back. Downloads are verified by
 * [BlobTransferClient] before they become visible.
 */
@Singleton
class MirrorManager @Inject constructor(
    private val trackDao: TrackDao,
    private val exclusionDao: ExclusionDao,
    private val storage: LibraryStorage,
    private val preflight: StoragePreflight,
    private val downloadQueue: DownloadQueue,
    private val gate: MirrorGate,
) {

    private val _status = MutableStateFlow(MirrorStatus())
    val status: StateFlow<MirrorStatus> = _status.asStateFlow()

    private val _missing = MutableStateFlow<List<BlobRef>>(emptyList())
    val missing: StateFlow<List<BlobRef>> = _missing.asStateFlow()

    private val _downloads = MutableStateFlow(TransferActivity())
    val downloads: StateFlow<TransferActivity> = _downloads.asStateFlow()

    /** Serializes plan snapshots so an older plan cannot overwrite a newer one. */
    private val planMutex = Mutex()

    suspend fun refreshStatus(): MirrorStatus = plan().toStatus()

    suspend fun plan(): MirrorPlan = planMutex.withLock {
        val plan = computePlan()
        _status.value = plan.toStatus()
        _missing.value = plan.missing
        plan
    }

    private suspend fun computePlan(): MirrorPlan = withContext(Dispatchers.IO) {
        val freeBytes = preflight.freeBytes()
        if (!gate.enabled()) {
            return@withContext MirrorPlan(
                missing = emptyList(),
                bytesNeeded = 0,
                freeBytes = freeBytes,
                canProceed = true,
                shortfallBytes = 0,
            )
        }

        val tracks = trackDao.observeAll().first()
            .filter { track -> track.deletedAt == null }
            .sortedWith(compareBy({ track -> track.addedAt }, { track -> track.id }))
        val excluded = exclusionDao.getAll().map { exclusion -> exclusion.trackId }.toSet()
        val usedPaths = usedPaths(tracks)
        val missing = mutableListOf<BlobRef>()
        val countedAudio = mutableSetOf<String>()
        var bytesNeeded = 0L

        for (track in tracks) {
            if (track.id in excluded) {
                continue
            }
            val hash = track.downloadHash ?: track.blobHash ?: continue
            val relativePath = plannedAudioPath(track, usedPaths)
            val target = storage.fileFor(relativePath)
            val settled = track.downloadHash == null &&
                target.isFile &&
                target.length() == track.fileSize
            if (settled) {
                // Repair rows left without a path when a pass was interrupted
                // after the file reached its destination.
                val absolute = target.absolutePath
                if (track.filePath != absolute) {
                    trackDao.upsert(track.copy(filePath = absolute))
                }
                continue
            }
            val size = if (track.downloadHash == null) track.fileSize else 0L
            missing += BlobRef(
                hash = hash,
                size = size,
                kind = BlobKind.Audio,
                trackId = track.id,
                relativePath = relativePath,
                title = track.title,
                artist = track.artist,
                album = track.album,
                albumArtist = track.albumArtist,
            )
            if (countedAudio.add(hash)) {
                bytesNeeded += size
            }
        }

        val artworkSeen = mutableSetOf<String>()
        for (track in tracks) {
            if (track.id in excluded) {
                continue
            }
            val hash = track.artworkHash ?: continue
            if (!artworkSeen.add(hash)) {
                continue
            }
            if (storage.artworkFile(hash).isFile) {
                continue
            }
            missing += BlobRef(
                hash = hash,
                size = 0,
                kind = BlobKind.Artwork,
                title = track.title,
                artist = track.artist,
                album = track.album,
                albumArtist = track.albumArtist,
            )
        }

        val assessment = preflight.assess(bytesNeeded, freeBytes)
        MirrorPlan(
            missing = missing,
            bytesNeeded = bytesNeeded,
            freeBytes = assessment.freeBytes,
            canProceed = assessment.canProceed,
            shortfallBytes = assessment.shortfallBytes,
        )
    }

    /**
     * Transfers every missing blob, at most two at a time. A failed audio
     * transfer leaves the row missing so the next pass retries it; an existing
     * playable file is never removed by a failed replacement.
     */
    suspend fun download(
        plan: MirrorPlan,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): MirrorDownloadResult {
        if (plan.missing.isEmpty()) {
            _status.value = plan.toStatus()
            _missing.value = plan.missing
            _downloads.value = TransferActivity()
            return MirrorDownloadResult(downloaded = 0, failed = 0)
        }
        if (!plan.canProceed) {
            _status.value = plan.toStatus()
            _missing.value = plan.missing
            _downloads.value = TransferActivity()
            return MirrorDownloadResult(
                downloaded = 0,
                failed = 0,
                blocked = true,
            )
        }

        val total = plan.bytesNeeded
        val plannedKeys = plan.missing.map { it.key }.toSet()
        _downloads.update { current ->
            current.copy(
                running = true,
                active = emptyList(),
                filesTotal = plan.missing.size,
                filesDone = 0,
                filesFailed = 0,
                bytesTotal = total,
                bytesDone = 0L,
                failed = current.failed.filterNot { it.key in plannedKeys },
            )
        }

        fun publishProgress() {
            onProgress(_downloads.value.bytesDone, total)
        }

        fun addActive(ref: BlobRef, key: String) {
            _downloads.update { current ->
                current.copy(
                    active = current.active + ActiveTransfer(
                        key = key,
                        hash = ref.hash,
                        kind = ref.kind,
                        title = ref.title.orEmpty(),
                        artist = ref.artist,
                        album = ref.album,
                        trackId = ref.trackId,
                        bytesTotal = if (ref.kind == BlobKind.Audio) ref.size else 0L,
                    ),
                )
            }
        }

        fun updateActive(key: String, done: Long, fileTotal: Long) {
            _downloads.update { current ->
                val index = current.active.indexOfFirst { transfer -> transfer.key == key }
                if (index < 0) {
                    return@update current
                }
                val old = current.active[index]
                val updated = old.copy(
                    bytesDone = done.coerceAtLeast(0L),
                    bytesTotal = fileTotal.coerceAtLeast(0L),
                )
                val delta = if (updated.kind == BlobKind.Audio) {
                    updated.bytesDone - old.bytesDone
                } else {
                    0L
                }
                current.copy(
                    active = current.active.toMutableList().also { it[index] = updated },
                    bytesDone = (current.bytesDone + delta).coerceAtLeast(0L),
                )
            }
        }

        fun finishActive(ref: BlobRef, key: String, success: Boolean, bytes: Long) {
            _downloads.update { current ->
                val item = current.active.firstOrNull { transfer -> transfer.key == key }
                val active = current.active.filterNot { transfer -> transfer.key == key }
                val finalBytes = if (success && ref.kind == BlobKind.Audio) {
                    when {
                        bytes > 0 -> bytes
                        ref.size > 0 -> ref.size
                        else -> item?.bytesTotal ?: 0L
                    }
                } else {
                    0L
                }
                val inFlight = if (item?.kind == BlobKind.Audio) item.bytesDone else 0L
                current.copy(
                    active = active,
                    filesDone = current.filesDone + 1,
                    filesFailed = current.filesFailed + if (success) 0 else 1,
                    bytesDone = (current.bytesDone - inFlight + finalBytes).coerceAtLeast(0L),
                )
            }
        }

        var planned = false
        try {
            val outcomes = coroutineScope {
                plan.missing.map { ref ->
                    async(Dispatchers.IO) {
                        val key = ref.key
                        val destination = destinationFor(ref)
                        if (destination == null) {
                            finishActive(ref, key, success = false, bytes = 0)
                            publishProgress()
                            val error = SyncError.InvalidResponse("A missing blob had no local path")
                            val failure = TransferFailure(
                                key = ref.key,
                                hash = ref.hash,
                                kind = ref.kind,
                                title = ref.title.orEmpty(),
                                artist = ref.artist,
                                album = ref.album,
                                trackId = ref.trackId,
                                error = error,
                            )
                            _downloads.update { current ->
                                current.copy(
                                    failed = current.failed.filterNot { it.key == failure.key } +
                                        failure,
                                )
                            }
                            return@async Outcome(
                                ref,
                                TransferResult.Failure(ref.hash, error),
                            )
                        }
                        var lastPercent = -2
                        // Mark the row active only once a concurrency permit is
                        // held; otherwise a large mirror would queue hundreds of
                        // "active" rows and bloat the server page.
                        val result = downloadQueue.download(
                            ref = ref,
                            destination = destination,
                            onStart = { addActive(ref, key) },
                        ) { done, fileTotal ->
                            val percent = if (fileTotal > 0) {
                                ((done * 100) / fileTotal).toInt().coerceIn(0, 100)
                            } else {
                                -1
                            }
                            if (percent != lastPercent || done >= fileTotal) {
                                lastPercent = percent
                                updateActive(key, done, fileTotal)
                                publishProgress()
                            }
                        }
                        val success = result is TransferResult.Success
                        val bytes = (result as? TransferResult.Success)?.bytes ?: 0L
                        finishActive(ref, key, success = success, bytes = bytes)
                        publishProgress()
                        if (success) {
                            // Apply each file as it lands so the row leaves the
                            // missing list immediately, even if a later transfer
                            // is cancelled or fails.
                            withContext(NonCancellable) {
                                if (ref.kind == BlobKind.Audio) {
                                    applyDownloaded(ref)
                                }
                                removeFromMissing(ref)
                            }
                        } else {
                            val failure = TransferFailure(
                                key = ref.key,
                                hash = ref.hash,
                                kind = ref.kind,
                                title = ref.title.orEmpty(),
                                artist = ref.artist,
                                album = ref.album,
                                trackId = ref.trackId,
                                error = (result as TransferResult.Failure).error,
                            )
                            _downloads.update { current ->
                                current.copy(
                                    failed = current.failed.filterNot { it.key == failure.key } +
                                        failure,
                                )
                            }
                        }
                        Outcome(ref, result)
                    }
                }.awaitAll()
            }

            var downloaded = 0
            var failedAudio = 0
            var firstError: SyncError? = null
            for (outcome in outcomes) {
                when (val result = outcome.result) {
                    is TransferResult.Success -> {
                        if (outcome.ref.kind == BlobKind.Audio) {
                            downloaded++
                        }
                    }
                    is TransferResult.Failure -> {
                        if (outcome.ref.kind == BlobKind.Audio) {
                            markUnavailable(outcome.ref)
                            failedAudio++
                            if (firstError == null || result.error.severity() > firstError.severity()) {
                                firstError = result.error
                            }
                        }
                    }
                }
            }

            val refreshed = plan()
            planned = true
            _downloads.update { it.copy(running = false, active = emptyList()) }
            return MirrorDownloadResult(
                downloaded = downloaded,
                failed = failedAudio,
                blocked = refreshed.missing.isNotEmpty() && !refreshed.canProceed,
                error = firstError,
            )
        } finally {
            if (!planned) {
                withContext(NonCancellable) { runCatching { plan() } }
            }
            _downloads.update { current ->
                if (current.running || current.active.isNotEmpty()) {
                    current.copy(running = false, active = emptyList())
                } else {
                    current
                }
            }
        }
    }

    private suspend fun removeFromMissing(ref: BlobRef) = planMutex.withLock {
        _missing.update { current ->
            current.filterNot { item ->
                item.kind == ref.kind &&
                    item.hash == ref.hash &&
                    (ref.kind != BlobKind.Audio || item.trackId == ref.trackId)
            }
        }
        _downloads.update { current ->
            current.copy(failed = current.failed.filterNot { it.key == ref.key })
        }
    }

    /** Downloads one missing row without starting a full mirror pass. */
    suspend fun downloadSingle(ref: BlobRef): MirrorDownloadResult? {
        val current = plan()
        val target = current.missing.firstOrNull { it.key == ref.key } ?: return null
        val bytes = if (target.kind == BlobKind.Audio) target.size else 0L
        val assessment = preflight.assess(bytes, current.freeBytes)
        return download(
            current.copy(
                missing = listOf(target),
                bytesNeeded = bytes,
                freeBytes = assessment.freeBytes,
                canProceed = assessment.canProceed,
                shortfallBytes = assessment.shortfallBytes,
            ),
        )
    }

    private suspend fun applyDownloaded(ref: BlobRef) {
        val trackId = ref.trackId ?: return
        val relativePath = ref.relativePath ?: return
        if (exclusionDao.isExcluded(trackId)) {
            return
        }
        val track = trackDao.getById(trackId) ?: return
        val canonical = track.downloadHash ?: track.blobHash
        if (canonical != ref.hash) {
            return
        }
        val target = storage.fileFor(relativePath)
        if (!target.isFile) {
            return
        }
        trackDao.upsert(
            track.copy(
                relativePath = relativePath,
                filePath = target.absolutePath,
                fileSize = target.length(),
                blobHash = ref.hash,
                downloadHash = null,
            ),
        )
    }

    private suspend fun markUnavailable(ref: BlobRef) {
        val trackId = ref.trackId ?: return
        val track = trackDao.getById(trackId) ?: return
        if (track.filePath.isNotBlank() && File(track.filePath).isFile) {
            return
        }
        trackDao.upsert(track.copy(filePath = ""))
    }

    private fun destinationFor(ref: BlobRef): File? = when (ref.kind) {
        BlobKind.Audio -> ref.relativePath?.let { path -> storage.fileFor(path) }
        BlobKind.Artwork -> storage.artworkFile(ref.hash)
    }

    private fun MirrorPlan.toStatus(): MirrorStatus = MirrorStatus(
        missingBlobs = missing.size,
        bytesNeeded = bytesNeeded,
        freeBytes = freeBytes,
        shortfallBytes = shortfallBytes,
        lowStorage = missing.isNotEmpty() && !canProceed,
    )

    private fun usedPaths(tracks: List<TrackEntity>): Map<String, String> {
        val prefix = storage.musicDir.absolutePath + File.separator
        val paths = mutableMapOf<String, String>()
        for (track in tracks) {
            if (track.relativePath.isNotBlank()) {
                paths.putIfAbsent(track.relativePath, track.id)
            }
            if (track.filePath.startsWith(prefix)) {
                paths.putIfAbsent(track.filePath.removePrefix(prefix), track.id)
            }
        }
        return paths
    }

    private fun plannedAudioPath(
        track: TrackEntity,
        usedPaths: Map<String, String>,
    ): String {
        val raw = track.relativePath.replace('\\', '/').trim()
        val segments = raw.split('/').filter { segment -> segment.isNotEmpty() }
        val unsafe = raw.startsWith("/") ||
            segments.isEmpty() ||
            segments.any { segment -> segment == "." || segment == ".." }
        val base = if (unsafe) {
            val extension = raw.substringAfterLast('.', "").takeIf { it.isNotBlank() }
            "Recovered/${track.id}${extension?.let { ".$it" } ?: ""}"
        } else {
            raw
        }
        val owner = usedPaths[base]
        return if (owner != null && owner != track.id) {
            appendTrackId(base, track.id)
        } else {
            base
        }
    }

    private fun appendTrackId(path: String, trackId: String): String {
        val slash = path.lastIndexOf('/')
        val directory = if (slash >= 0) path.substring(0, slash + 1) else ""
        val name = path.substring(slash + 1)
        val dot = name.lastIndexOf('.')
        val id = LibraryPaths.sanitizeSegment(trackId)
        val suffixed = if (dot > 0) {
            name.substring(0, dot) + "-" + id + name.substring(dot)
        } else {
            name + "-" + id
        }
        return directory + LibraryPaths.sanitizeSegment(suffixed)
    }

    private fun SyncError.severity(): Int = when (this) {
        SyncError.TokenRevoked -> 5
        SyncError.Offline -> 4
        is SyncError.Network -> 3
        is SyncError.Http -> 2
        is SyncError.InvalidResponse -> 1
    }

    private data class Outcome(
        val ref: BlobRef,
        val result: TransferResult,
    )
}
