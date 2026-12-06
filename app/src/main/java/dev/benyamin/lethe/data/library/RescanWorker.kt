package dev.benyamin.lethe.data.library

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Reconciles the mirrored music directory with the database in the background. */
@HiltWorker
class RescanWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val scanner: LibraryScanner,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val result = runCatching { scanner.rescan() }.getOrElse {
            return Result.failure()
        }
        return Result.success(
            workDataOf(
                KEY_ADDED to result.added,
                KEY_UPDATED to result.updated,
                KEY_MISSING to result.missing,
            ),
        )
    }

    companion object {
        const val UNIQUE_NAME = "library-rescan"
        const val KEY_ADDED = "added"
        const val KEY_UPDATED = "updated"
        const val KEY_MISSING = "missing"

        fun request() = OneTimeWorkRequestBuilder<RescanWorker>().build()
    }
}
