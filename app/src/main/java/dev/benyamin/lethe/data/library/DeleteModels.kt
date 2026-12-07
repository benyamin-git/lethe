package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.sync.SyncError

sealed interface DeleteScope {
    data object Device : DeleteScope
    data object Everywhere : DeleteScope
}

/** Counts shown by the delete dialog before anything is removed. */
data class DeletePreview(
    val trackCount: Int,
    val playlistCount: Int,
    /**
     * False when any selected track exists only here or has an unpushed edit:
     * "This device" must not become the only copy's deletion.
     */
    val deviceAvailable: Boolean,
)

sealed interface DeleteResult {
    data object Deleted : DeleteResult
    data object Missing : DeleteResult

    /** "This device" needs a server copy, so a local-only track cannot be excluded. */
    data object NotSynced : DeleteResult
}

sealed interface RestoreResult {
    data object Restored : RestoreResult
    data object Missing : RestoreResult
    data object Conflict : RestoreResult
    data class Failure(val error: SyncError) : RestoreResult
}
