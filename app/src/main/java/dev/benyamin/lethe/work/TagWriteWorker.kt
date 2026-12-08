package dev.benyamin.lethe.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.tags.TagWriteResult
import dev.benyamin.lethe.data.tags.TagWriter
import javax.inject.Inject
import javax.inject.Singleton

/** Rewrites one track's file in the background after an explicit write request. */
@HiltWorker
class TagWriteWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val tagWriter: TagWriter,
    private val uploadQueue: UploadQueue,
    private val syncTrigger: SyncTrigger,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val trackId = inputData.getString(KEY_TRACK_ID) ?: return Result.failure()
        return when (tagWriter.write(trackId)) {
            is TagWriteResult.Success -> {
                uploadQueue.enqueue(trackId)
                syncTrigger.request(foreground = false)
                Result.success()
            }
            is TagWriteResult.Failure -> Result.failure()
        }
    }

    companion object {
        const val KEY_TRACK_ID = "trackId"

        fun request(trackId: String) = OneTimeWorkRequestBuilder<TagWriteWorker>()
            .setInputData(workDataOf(KEY_TRACK_ID to trackId))
            .build()

        fun uniqueName(trackId: String): String = "tag-write-$trackId"
    }
}

/**
 * Queues a rewrite per track, replacing any earlier request for the same track
 * so rapid edits collapse into one final write.
 */
@Singleton
class TagWriteScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun enqueue(trackId: String): Boolean = runCatching {
        WorkManager.getInstance(context).enqueueUniqueWork(
            TagWriteWorker.uniqueName(trackId),
            ExistingWorkPolicy.REPLACE,
            TagWriteWorker.request(trackId),
        )
    }.isSuccess
}
