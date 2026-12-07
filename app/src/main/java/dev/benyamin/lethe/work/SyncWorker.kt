package dev.benyamin.lethe.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.SyncEngine
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.SyncResult
import kotlinx.coroutines.flow.first

/** Runs one sync pass; pending blobs are published before their tracks are pushed. */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val engine: SyncEngine,
    private val configRepository: ServerConfigRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (configRepository.config.first() == null) {
            return Result.success()
        }
        if (configRepository.authRevoked.first()) {
            // The token is invalid until the user enters a new one.
            return Result.success()
        }

        return when (val result = engine.sync()) {
            is SyncResult.Success -> Result.success()
            is SyncResult.Partial -> Result.success()
            is SyncResult.Failure -> when (val error = result.error) {
                SyncError.Offline, is SyncError.Network -> Result.retry()
                is SyncError.Http -> if (error.code >= 500) Result.retry() else Result.success()
                SyncError.TokenRevoked, is SyncError.InvalidResponse -> Result.success()
            }
        }
    }
}
