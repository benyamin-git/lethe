package dev.benyamin.lethe.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.SyncEngine
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.SyncOutcome
import dev.benyamin.lethe.data.sync.SyncProgressStore
import dev.benyamin.lethe.data.sync.SyncResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs one sync pass; pending blobs are published before their tracks are
 * pushed. A user-started pass runs in the foreground so closing the app does
 * not cancel a long first upload.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val engine: SyncEngine,
    private val configRepository: ServerConfigRepository,
    private val progressStore: SyncProgressStore,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (configRepository.config.first() == null) {
            return Result.success()
        }
        if (configRepository.authRevoked.first()) {
            // The token is invalid until the user enters a new one.
            return Result.success()
        }

        val foreground = inputData.getBoolean(KEY_FOREGROUND, false)
        if (!foreground && progressStore.current().running) {
            // A user-started pass is already in progress; do not reset its
            // progress or wait behind it with a background worker.
            return Result.success()
        }
        val notifications = if (foreground) {
            SyncNotifications(applicationContext, id)
        } else {
            null
        }
        progressStore.start()
        if (notifications != null) {
            setForeground(
                ForegroundInfo(
                    notifications.notificationId,
                    notifications.foreground(progressStore.current()),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                ),
            )
        }
        val progressScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        if (notifications != null) {
            progressScope.launch {
                progressStore.progress.collect { progress -> notifications.update(progress) }
            }
        }

        return try {
            val result = engine.sync(progressStore)
            progressStore.finish(result.outcome(), result.message())
            result.toWorkerResult()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                progressStore.finish(SyncOutcome.Failure, CANCELLED_MESSAGE)
            }
            throw cancelled
        } catch (error: Exception) {
            progressStore.finish(SyncOutcome.Failure, error.message)
            Result.failure()
        } finally {
            progressScope.cancel()
            notifications?.clear()
        }
    }

    private fun SyncResult.toWorkerResult(): Result = when (this) {
        is SyncResult.Success, is SyncResult.Partial -> Result.success()
        is SyncResult.Failure -> when (val reason = error) {
            SyncError.Offline, is SyncError.Network -> Result.retry()
            is SyncError.Http -> if (reason.code >= 500) Result.retry() else Result.success()
            SyncError.TokenRevoked, is SyncError.InvalidResponse -> Result.success()
        }
    }

    private fun SyncResult.outcome(): SyncOutcome = when (this) {
        is SyncResult.Success -> SyncOutcome.Success
        is SyncResult.Partial -> SyncOutcome.Partial
        is SyncResult.Failure -> SyncOutcome.Failure
    }

    private fun SyncResult.message(): String? = when (this) {
        is SyncResult.Success -> null
        is SyncResult.Partial -> error
        is SyncResult.Failure -> error.javaClass.simpleName
    }

    companion object {
        const val KEY_FOREGROUND = "foreground"
        private const val CANCELLED_MESSAGE = "Cancelled"

        fun inputData(foreground: Boolean) = workDataOf(KEY_FOREGROUND to foreground)
    }
}
