package dev.benyamin.lethe.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.benyamin.lethe.data.download.DownloadItemStatus
import dev.benyamin.lethe.data.download.DownloadActiveJobs
import dev.benyamin.lethe.data.download.DownloadQueueRunner
import dev.benyamin.lethe.data.download.DownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runner: DownloadQueueRunner,
    private val repository: DownloadRepository,
    private val activeJobs: DownloadActiveJobs,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val notifications = DownloadNotifications(applicationContext, id)
        val initial = repository.observeActive().first()
        if (initial.none { item -> item.status in QUEUED_OR_IN_FLIGHT }) {
            notifications.clear()
            return Result.success()
        }
        setForeground(
            ForegroundInfo(
                notifications.notificationId,
                notifications.foreground(initial),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            ),
        )
        val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val observer = observerScope.launch {
            repository.observeActive().collect { items -> notifications.update(items) }
        }
        return try {
            runner.run {}
            Result.success()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                activeJobs.cancelAll()
                repository.deleteActiveAndQueued()
                notifications.clear()
            }
            throw cancelled
        } finally {
            observer.cancel()
            observerScope.cancel()
            notifications.clear()
        }
    }

    private companion object {
        val QUEUED_OR_IN_FLIGHT = setOf(
            DownloadItemStatus.Queued.wireName,
            DownloadItemStatus.Downloading.wireName,
            DownloadItemStatus.Converting.wireName,
            DownloadItemStatus.Importing.wireName,
        )
    }
}
