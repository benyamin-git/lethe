package dev.benyamin.lethe.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.benyamin.lethe.data.settings.NetworkPolicy
import dev.benyamin.lethe.data.settings.TransferGate
import dev.benyamin.lethe.data.sync.BlobTransferClient
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.TransferResult
import java.io.File
import kotlinx.coroutines.flow.first

/**
 * Runs one resumable blob transfer in the foreground. Unique work per hash
 * means a repeated request resumes the same partial upload or download instead
 * of starting a second stream.
 */
@HiltWorker
class TransferWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val transfers: BlobTransferClient,
    private val configRepository: ServerConfigRepository,
    private val transferGate: TransferGate,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (configRepository.config.first() == null) {
            return Result.success()
        }
        if (configRepository.authRevoked.first()) {
            return Result.success()
        }
        if (transferGate.blockReason() != null) {
            // Keep the partial file and retry on a network the policy allows.
            return Result.retry()
        }

        val hash = inputData.getString(KEY_HASH) ?: return Result.failure()
        val direction = inputData.getString(KEY_DIRECTION) ?: return Result.failure()
        val path = inputData.getString(KEY_PATH) ?: return Result.failure()
        if (direction != DIRECTION_UPLOAD && direction != DIRECTION_DOWNLOAD) {
            return Result.failure()
        }

        val file = File(path)
        val notifications = TransferNotifications(applicationContext, id, hash)
        val initialTotal = if (direction == DIRECTION_UPLOAD) file.length() else 0L
        setForeground(
            ForegroundInfo(
                notifications.notificationId,
                notifications.foreground(direction, 0, initialTotal),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            ),
        )

        var lastPercent = -1
        val onProgress: (Long, Long) -> Unit = { done, total ->
            val percent = if (total <= 0) 0 else ((done * 100) / total).toInt()
            if (percent != lastPercent) {
                lastPercent = percent
                notifications.update(direction, done, total)
            }
        }

        return try {
            val result = when (direction) {
                DIRECTION_UPLOAD -> transfers.upload(hash, file, onProgress)
                else -> transfers.download(hash, file, onProgress)
            }
            when (result) {
                is TransferResult.Success -> Result.success(
                    workDataOf(KEY_HASH to result.hash, KEY_BYTES to result.bytes),
                )
                is TransferResult.Failure -> retryOrFail(result.error)
            }
        } finally {
            notifications.clear()
        }
    }

    private fun retryOrFail(error: SyncError): Result = when (error) {
        SyncError.Offline, is SyncError.Network -> Result.retry()
        is SyncError.Http -> if (error.code >= 500) Result.retry() else Result.failure()
        SyncError.TokenRevoked, is SyncError.InvalidResponse -> Result.failure()
    }

    companion object {
        const val KEY_HASH = "hash"
        const val KEY_DIRECTION = "direction"
        const val KEY_PATH = "path"
        const val KEY_BYTES = "bytes"

        const val DIRECTION_UPLOAD = "upload"
        const val DIRECTION_DOWNLOAD = "download"

        fun uniqueName(hash: String): String = "transfer-$hash"

        fun request(
            hash: String,
            direction: String,
            path: String,
            policy: NetworkPolicy = NetworkPolicy(),
        ) = OneTimeWorkRequestBuilder<TransferWorker>()
            .setInputData(
                workDataOf(
                    KEY_HASH to hash,
                    KEY_DIRECTION to direction,
                    KEY_PATH to path,
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(policy.transferNetworkType())
                    .build(),
            )
            .build()
    }
}
