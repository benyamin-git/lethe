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
import dev.benyamin.lethe.data.backup.RestoreResult
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.SyncScheduler
import dev.benyamin.lethe.data.sync.SyncStateRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Replaces local metadata from a confirmed archive, then asks sync to pull the
 * server's newer changes and the mirror to restore canonical audio blobs.
 */
@HiltWorker
class RestoreWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val archive: AppDataArchive,
    private val files: ArchiveFiles,
    private val configRepository: ServerConfigRepository,
    private val syncState: SyncStateRepository,
    private val syncScheduler: SyncScheduler,
    private val mirrorScheduler: MirrorScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uri = inputData.getString(KEY_URI)?.let(Uri::parse)
            ?: return Result.failure()

        val result = withContext(Dispatchers.IO) {
            archive.importFrom({ files.open(uri) }) { done, total ->
                setProgressAsync(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
            }
        }

        return when (result) {
            is RestoreResult.Success -> {
                if (configRepository.config.first() != null) {
                    // The cursor describes the old library's position. Rewind
                    // it so the next pull replays server changes onto the
                    // restored rows and fills any gaps.
                    syncState.setCursor(0)
                    syncScheduler.syncNow()
                    mirrorScheduler.enqueue()
                }
                Result.success(
                    workDataOf(
                        KEY_TRACKS to result.tracks,
                        KEY_PLAYLISTS to result.playlists,
                        KEY_EVENTS to result.playEvents,
                        KEY_ARTWORK to result.artwork,
                    ),
                )
            }
            is RestoreResult.Rejected -> Result.failure(
                workDataOf(KEY_REJECTION to result.reason.name),
            )
            is RestoreResult.Failed -> Result.failure(
                workDataOf(KEY_ERROR to result.message.orEmpty()),
            )
        }
    }

    companion object {
        const val UNIQUE_NAME = "app-data-restore"
        const val KEY_URI = "uri"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_TRACKS = "tracks"
        const val KEY_PLAYLISTS = "playlists"
        const val KEY_EVENTS = "events"
        const val KEY_ARTWORK = "artwork"
        const val KEY_REJECTION = "rejection"
        const val KEY_ERROR = "error"

        fun request(uri: Uri) = OneTimeWorkRequestBuilder<RestoreWorker>()
            .setInputData(workDataOf(KEY_URI to uri.toString()))
            .build()
    }
}
