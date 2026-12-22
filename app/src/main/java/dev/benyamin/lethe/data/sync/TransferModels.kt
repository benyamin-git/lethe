package dev.benyamin.lethe.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed interface TransferResult {
    data class Success(val hash: String, val bytes: Long) : TransferResult

    data class Failure(val hash: String, val error: SyncError) : TransferResult
}

/** Size of a published blob, from the server's HEAD response. */
data class BlobHead(val size: Long)

/**
 * One transfer currently in flight. Lives in memory only; the server page
 * shows it while a sync or mirror pass is running.
 */
data class ActiveTransfer(
    val key: String,
    val hash: String,
    val kind: BlobKind,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val trackId: String? = null,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
)

/** One blob that failed during the last upload or download pass. */
data class TransferFailure(
    val key: String,
    val hash: String,
    val kind: BlobKind,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val trackId: String? = null,
    val error: SyncError,
)

/** Observable state of one upload or download pass. */
data class TransferActivity(
    val running: Boolean = false,
    val active: List<ActiveTransfer> = emptyList(),
    val filesTotal: Int = 0,
    val filesDone: Int = 0,
    val filesFailed: Int = 0,
    val bytesTotal: Long = 0L,
    val bytesDone: Long = 0L,
    val failed: List<TransferFailure> = emptyList(),
)

@Serializable
data class UploadSession(
    @SerialName("upload_id") val uploadId: String?,
    val offset: Long,
    @SerialName("already_exists") val alreadyExists: Boolean,
)

sealed interface AppendOutcome {
    data class Appended(val offset: Long) : AppendOutcome

    /** The server already holds a different prefix length; resume there. */
    data class OffsetMismatch(val offset: Long) : AppendOutcome
}

@Serializable
data class UploadedBlob(val hash: String, val size: Long)
