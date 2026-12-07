package dev.benyamin.lethe.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed interface TransferResult {
    data class Success(val hash: String, val bytes: Long) : TransferResult

    data class Failure(val hash: String, val error: SyncError) : TransferResult
}

/** Size of a published blob, from the server's HEAD response. */
data class BlobHead(val size: Long)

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
