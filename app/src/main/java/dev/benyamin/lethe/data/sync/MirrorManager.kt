package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryPaths
import dev.benyamin.lethe.data.library.LibraryStorage
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
    private val downloads: DownloadQueue,
    private val gate: MirrorGate,
) {

    private val _status = MutableStateFlow(MirrorStatus())
    val status: StateFlow<MirrorStatus> = _status.asStateFlow()

    suspend fun refreshStatus(): MirrorStatus = plan().toStatus()

    suspend fun plan(): MirrorPlan {
        val plan = computePlan()
        _status.value = plan.toStatus()
        return plan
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
                continue
            }
            val size = if (track.downloadHash == null) track.fileSize else 0L
            missing += BlobRef(
                hash = hash,
                size = size,
                kind = BlobKind.Audio,
                trackId = track.id,
                relativePath = relativePath,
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
            missing += BlobRef(hash = hash, size = 0, kind = BlobKind.Artwork)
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
            return MirrorDownloadResult(downloaded = 0, failed = 0)
        }
        if (!plan.canProceed) {
            _status.value = plan.toStatus()
            return MirrorDownloadResult(
                downloaded = 0,
                failed = 0,
                blocked = true,
            )
        }

        val total = plan.bytesNeeded
        val completed = AtomicLong(0)
        val outcomes = coroutineScope {
            plan.missing.map { ref ->
                async(Dispatchers.IO) {
                    val destination = destinationFor(ref)
                    if (destination == null) {
                        return@async Outcome(
                            ref,
                            TransferResult.Failure(
                                ref.hash,
                                SyncError.InvalidResponse("A missing blob had no local path"),
                            ),
                        )
                    }
                    var lastBytes = 0L
                    val result = downloads.download(ref, destination) { done, fileTotal ->
                        val overall = completed.get() + done - lastBytes
                        lastBytes = done
                        onProgress(overall, total)
                    }
                    val bytes = (result as? TransferResult.Success)?.bytes ?: 0L
                    if (bytes > 0) {
                        completed.addAndGet(bytes)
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
                        applyDownloaded(outcome.ref)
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
        _status.value = refreshed.toStatus()
        return MirrorDownloadResult(
            downloaded = downloaded,
            failed = failedAudio,
            blocked = refreshed.missing.isNotEmpty() && !refreshed.canProceed,
            error = firstError,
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
