package dev.benyamin.lethe.data.sync

import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import dev.benyamin.lethe.work.SyncWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSchedulerTest {

    @Test
    fun periodicAndExpeditedWorkUseUniqueNamesAndNetworkConstraints() {
        val enqueuer = RecordingSyncWorkEnqueuer()
        val connectivity = RecordingConnectivityObserver()
        val scheduler = SyncScheduler(enqueuer, connectivity)

        scheduler.schedulePeriodic()
        scheduler.schedulePeriodic()
        scheduler.syncNow()
        scheduler.syncNow()

        assertEquals(2, enqueuer.periodic.size)
        assertTrue(enqueuer.periodic.all { call -> call.name == SyncScheduler.PERIODIC_WORK_NAME })
        assertTrue(enqueuer.periodic.all { call ->
            call.policy == ExistingPeriodicWorkPolicy.UPDATE
        })

        assertEquals(2, enqueuer.now.size)
        assertTrue(enqueuer.now.all { call -> call.name == SyncScheduler.NOW_WORK_NAME })
        assertTrue(enqueuer.now.all { call -> call.policy == ExistingWorkPolicy.KEEP })
        assertEquals(
            NetworkType.CONNECTED,
            scheduler.networkConstraints().requiredNetworkType,
        )
    }

    @Test
    fun userStartedSyncRunsInTheForeground() {
        val enqueuer = RecordingSyncWorkEnqueuer()
        val scheduler = SyncScheduler(enqueuer, RecordingConnectivityObserver())

        scheduler.syncNow(foreground = true)

        assertEquals(1, enqueuer.now.size)
        assertTrue(
            SyncWorker.inputData(foreground = true)
                .getBoolean(SyncWorker.KEY_FOREGROUND, false),
        )
        assertTrue(
            !SyncWorker.inputData(foreground = false)
                .getBoolean(SyncWorker.KEY_FOREGROUND, false),
        )
    }

    @Test
    fun connectivityIsRegisteredOnceAndTriggersASync() {
        val enqueuer = RecordingSyncWorkEnqueuer()
        val connectivity = RecordingConnectivityObserver()
        val scheduler = SyncScheduler(enqueuer, connectivity)

        scheduler.observeConnectivity()
        scheduler.observeConnectivity()
        connectivity.onAvailable?.invoke()

        assertEquals(1, connectivity.registrations)
        assertEquals(1, enqueuer.now.size)
        assertEquals(SyncScheduler.NOW_WORK_NAME, enqueuer.now.single().name)
    }
}
