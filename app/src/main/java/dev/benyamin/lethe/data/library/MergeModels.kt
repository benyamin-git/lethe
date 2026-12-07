package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.sync.SyncError

/** Which side of a duplicate pair supplies the merged fields. */
enum class MergeSide { Survivor, Loser }

data class MergeChoice(
    val survivorId: String,
    val loserId: String,
    val keepMetadataFrom: MergeSide,
    val keepBlobFrom: MergeSide,
)

sealed interface MergeResult {
    data class Success(val survivorId: String, val revision: Long) : MergeResult

    /** The pair has changed on the server since this device last synced. */
    data object Conflict : MergeResult

    /** One of the tracks has never reached the server, so it cannot be folded. */
    data object NotSynced : MergeResult

    data object Missing : MergeResult

    data class Failure(val error: SyncError) : MergeResult
}
