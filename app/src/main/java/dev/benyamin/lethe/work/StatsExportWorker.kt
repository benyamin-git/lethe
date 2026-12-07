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
import dev.benyamin.lethe.data.stats.StatsExporter

/** Streams the play history into a picked document tree. */
@HiltWorker
class StatsExportWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val exporter: StatsExporter,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val treeUri = inputData.getString(KEY_TREE_URI)?.let(Uri::parse)
            ?: return Result.failure()
        val format = inputData.getString(KEY_FORMAT)
            ?: return Result.failure()
        var exported = 0
        val uri = runCatching {
            when (format) {
                FORMAT_JSON -> exporter.exportJson(treeUri) { count ->
                    exported = count
                    publishProgress(count)
                }
                FORMAT_CSV -> exporter.exportCsv(treeUri) { count ->
                    exported = count
                    publishProgress(count)
                }
                else -> error("Unknown stats export format: $format")
            }
        }.getOrElse {
            return Result.failure()
        }
        return Result.success(
            workDataOf(
                KEY_EXPORTED to exported,
                KEY_URI to uri.toString(),
            ),
        )
    }

    private fun publishProgress(count: Int) {
        if (count % PROGRESS_INTERVAL == 0) {
            setProgressAsync(workDataOf(KEY_EXPORTED to count))
        }
    }

    companion object {
        const val KEY_TREE_URI = "treeUri"
        const val KEY_FORMAT = "format"
        const val KEY_EXPORTED = "exported"
        const val KEY_URI = "uri"

        const val FORMAT_JSON = "json"
        const val FORMAT_CSV = "csv"

        private const val PROGRESS_INTERVAL = 250

        fun uniqueName(format: String) = "stats-export-$format"

        fun request(treeUri: Uri, format: String) =
            OneTimeWorkRequestBuilder<StatsExportWorker>()
                .setInputData(
                    workDataOf(
                        KEY_TREE_URI to treeUri.toString(),
                        KEY_FORMAT to format,
                    ),
                )
                .build()
    }
}
