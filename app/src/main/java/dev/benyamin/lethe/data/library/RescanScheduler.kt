package dev.benyamin.lethe.data.library

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Queues at most one pending library rescan. */
fun interface RescanScheduler {
    fun enqueue()
}

@Singleton
class WorkManagerRescanScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : RescanScheduler {

    override fun enqueue() {
        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                RescanWorker.UNIQUE_NAME,
                ExistingWorkPolicy.KEEP,
                RescanWorker.request(),
            )
        }
    }
}
