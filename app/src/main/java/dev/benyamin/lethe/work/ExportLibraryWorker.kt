package dev.benyamin.lethe.work

import android.content.Context
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.benyamin.lethe.data.library.LibraryExporter
import dev.benyamin.lethe.data.library.RescanScheduler

/** Exports every track with current tags into a picked document tree. */
@HiltWorker
class ExportLibraryWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val exporter: LibraryExporter,
    private val rescanScheduler: RescanScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val treeUri = inputData.getString(KEY_TREE_URI)?.let(Uri::parse)
            ?: return Result.failure()
        val result = runCatching {
            exporter.export(treeUri) { exported ->
                setProgressAsync(workDataOf(KEY_EXPORTED to exported))
            }
        }.getOrElse {
            return Result.failure()
        }
        rescanScheduler.enqueue()
        return Result.success(
            workDataOf(
                KEY_EXPORTED to result.exported,
                KEY_FAILED to result.failed.size,
            ),
        )
    }

    companion object {
        const val UNIQUE_NAME = "library-export"
        const val KEY_TREE_URI = "treeUri"
        const val KEY_EXPORTED = "exported"
        const val KEY_FAILED = "failed"

        fun request(treeUri: Uri) = OneTimeWorkRequestBuilder<ExportLibraryWorker>()
            .setInputData(workDataOf(KEY_TREE_URI to treeUri.toString()))
            .build()
    }
}
