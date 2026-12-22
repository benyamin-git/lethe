package dev.benyamin.lethe.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.benyamin.lethe.work.SyncWorker
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Requests a metadata sync from code that should not depend on WorkManager details. */
fun interface SyncTrigger {
    /**
     * [foreground] keeps a user-started sync alive after the screen closes by
     * running it as a foreground worker with a progress notification.
     */
    fun request(foreground: Boolean)

    /** Cancels a running user-started sync; the next pass resumes safely. */
    fun cancel() {}
}

/** The WorkManager surface used by [SyncScheduler], kept small for testing. */
interface SyncWorkEnqueuer {
    fun enqueuePeriodic(
        name: String,
        policy: ExistingPeriodicWorkPolicy,
        request: PeriodicWorkRequest,
    ): Operation?

    fun enqueueNow(
        name: String,
        policy: ExistingWorkPolicy,
        request: OneTimeWorkRequest,
    ): Operation?

    fun cancelNow() {}
}

@Singleton
class WorkManagerSyncEnqueuer @Inject constructor(
    @ApplicationContext private val context: Context,
) : SyncWorkEnqueuer {

    override fun enqueuePeriodic(
        name: String,
        policy: ExistingPeriodicWorkPolicy,
        request: PeriodicWorkRequest,
    ): Operation? = runCatching {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(name, policy, request)
    }.getOrNull()

    override fun enqueueNow(
        name: String,
        policy: ExistingWorkPolicy,
        request: OneTimeWorkRequest,
    ): Operation? = runCatching {
        WorkManager.getInstance(context).enqueueUniqueWork(name, policy, request)
    }.getOrNull()

    override fun cancelNow() {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(SyncScheduler.NOW_WORK_NAME)
        }
    }
}

/** Registers a network callback while the process is alive. */
fun interface ConnectivitySyncObserver {
    fun observe(onAvailable: () -> Unit)
}

@Singleton
class AndroidConnectivitySyncObserver @Inject constructor(
    @ApplicationContext private val context: Context,
) : ConnectivitySyncObserver {

    private var registered = false

    override fun observe(onAvailable: () -> Unit) {
        if (registered) {
            return
        }
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        registered = true
        runCatching {
            manager.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        onAvailable()
                    }
                },
            )
        }.onFailure {
            registered = false
        }
    }
}

/**
 * Queues metadata sync work. The periodic request is unique and runs every
 * fifteen minutes; "sync now" is a unique expedited request so repeated local
 * edits collapse into one pending run.
 */
@Singleton
class SyncScheduler @Inject constructor(
    private val enqueuer: SyncWorkEnqueuer,
    private val connectivity: ConnectivitySyncObserver,
) {

    fun schedulePeriodic() {
        enqueuer.enqueuePeriodic(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest(),
        )
    }

    fun syncNow(foreground: Boolean = false) {
        enqueuer.enqueueNow(
            NOW_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            nowRequest(foreground),
        )
    }

    fun cancelNow() {
        enqueuer.cancelNow()
    }

    fun observeConnectivity() {
        connectivity.observe { syncNow() }
    }

    internal fun periodicRequest(): PeriodicWorkRequest =
        PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .build()

    internal fun nowRequest(foreground: Boolean = false): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(networkConstraints())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(SyncWorker.inputData(foreground))
            .build()

    internal fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    companion object {
        const val PERIODIC_WORK_NAME = "lethe-sync-periodic"
        const val NOW_WORK_NAME = "lethe-sync-now"
    }
}
