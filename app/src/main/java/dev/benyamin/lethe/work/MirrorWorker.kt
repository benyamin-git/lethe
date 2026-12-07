package dev.benyamin.lethe.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.SyncError
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** Schedules one unique mirror pass; a running pass is never duplicated. */
@Singleton
class MirrorScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun enqueue() {
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.KEEP,
            MirrorWorker.request(),
        )
    }

    companion object {
        const val WORK_NAME = "lethe-mirror"
    }
}

/**
 * Downloads every blob the server knows about but this device is missing.
 * Progress is a foreground data-sync notification with a cancel action. Low
 * storage pauses the pass and retries later when space has been freed.
 */
@HiltWorker
class MirrorWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val mirror: MirrorManager,
    private val configRepository: ServerConfigRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (configRepository.config.first() == null) {
            return Result.success()
        }
        if (configRepository.authRevoked.first()) {
            return Result.success()
        }

        val plan = mirror.plan()
        if (plan.missing.isEmpty()) {
            return Result.success()
        }
        if (!plan.canProceed) {
            return Result.retry()
        }

        val notifications = TransferNotifications(applicationContext, id, "mirror")
        setForeground(
            ForegroundInfo(
                notifications.notificationId,
                notifications.foreground(
                    TransferWorker.DIRECTION_DOWNLOAD,
                    0,
                    plan.bytesNeeded,
                ),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            ),
        )

        var lastPercent = -1
        val onProgress: (Long, Long) -> Unit = { done, total ->
            val percent = if (total <= 0) {
                0
            } else {
                ((done * 100) / total).toInt().coerceIn(0, 100)
            }
            if (percent != lastPercent) {
                lastPercent = percent
                notifications.update(TransferWorker.DIRECTION_DOWNLOAD, done, total)
            }
        }

        return try {
            val result = mirror.download(plan, onProgress)
            when {
                result.blocked -> Result.retry()
                result.error == SyncError.Offline -> Result.retry()
                result.error is SyncError.Network -> Result.retry()
                else -> Result.success()
            }
        } finally {
            notifications.clear()
        }
    }

    companion object {

        fun request() = OneTimeWorkRequestBuilder<MirrorWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                1,
                TimeUnit.MINUTES,
            )
            .build()
    }
}
