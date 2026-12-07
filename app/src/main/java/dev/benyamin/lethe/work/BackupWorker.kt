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
import dev.benyamin.lethe.data.backup.AppDataArchive
import dev.benyamin.lethe.data.backup.ArchiveFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes the plain app-data ZIP into a folder the user picked. */
@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val archive: AppDataArchive,
    private val files: ArchiveFiles,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val treeUri = inputData.getString(KEY_TREE_URI)?.let(Uri::parse)
            ?: return Result.failure()
        val target = runCatching {
            files.create(treeUri, ArchiveFiles.fileName(System.currentTimeMillis()))
        }.getOrElse {
            return Result.failure()
        }

        val summary = try {
            withContext(Dispatchers.IO) {
                target.output.use { output ->
                    archive.exportTo(output) { done, total ->
                        setProgressAsync(
                            workDataOf(KEY_DONE to done, KEY_TOTAL to total),
                        )
                    }
                }
            }
        } catch (_: Exception) {
            target.output.runCatching { close() }
            files.delete(target.uri)
            return Result.failure()
        }

        return Result.success(
            workDataOf(
                KEY_TRACKS to summary.tracks,
                KEY_PLAYLISTS to summary.playlists,
                KEY_EVENTS to summary.playEvents,
                KEY_ARTWORK to summary.artwork,
                KEY_FILE_NAME to target.name,
            ),
        )
    }

    companion object {
        const val UNIQUE_NAME = "app-data-backup"
        const val KEY_TREE_URI = "treeUri"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_TRACKS = "tracks"
        const val KEY_PLAYLISTS = "playlists"
        const val KEY_EVENTS = "events"
        const val KEY_ARTWORK = "artwork"
        const val KEY_FILE_NAME = "fileName"

        fun request(treeUri: Uri) = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInputData(workDataOf(KEY_TREE_URI to treeUri.toString()))
            .build()
    }
}
