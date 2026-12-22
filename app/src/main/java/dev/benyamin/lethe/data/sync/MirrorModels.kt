package dev.benyamin.lethe.data.sync

import java.io.File

/** Which part of the library a content-addressed blob belongs to. */
enum class BlobKind {
    Audio,
    Artwork,
}

/**
 * One missing blob. [trackId] and [relativePath] are set for audio so a
 * download can update the row that owns the bytes; artwork is shared by hash.
 */
data class BlobRef(
    val hash: String,
    val size: Long,
    val kind: BlobKind,
    val trackId: String? = null,
    val relativePath: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
) {
    val key: String get() = "${kind.name}:$hash:${trackId.orEmpty()}"
}

/**
 * Everything the server knows about that is absent on this device. The safety
 * margin is already included in [canProceed] and [shortfallBytes].
 */
data class MirrorPlan(
    val missing: List<BlobRef>,
    val bytesNeeded: Long,
    val freeBytes: Long,
    val canProceed: Boolean,
    val shortfallBytes: Long,
)

/** Summary used by Home and Settings; [lowStorage] means work is paused. */
data class MirrorStatus(
    val missingBlobs: Int = 0,
    val bytesNeeded: Long = 0,
    val freeBytes: Long = 0,
    val shortfallBytes: Long = 0,
    val lowStorage: Boolean = false,
)

data class MirrorDownloadResult(
    val downloaded: Int,
    val failed: Int,
    val blocked: Boolean = false,
    val error: SyncError? = null,
)

/** Asks for a mirror pass without exposing WorkManager to the sync engine. */
fun interface MirrorTrigger {
    fun request()

    /** Stops the running mirror pass; a later request resumes from saved state. */
    fun cancel() {}
}

/** The download half of [BlobTransferClient], kept small for queue tests. */
fun interface BlobDownloader {
    suspend fun download(
        hash: String,
        destination: File,
        onProgress: (Long, Long) -> Unit,
    ): TransferResult
}
