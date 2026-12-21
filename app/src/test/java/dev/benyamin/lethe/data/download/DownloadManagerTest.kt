package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.FakeDownloadDao
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.work.DownloadScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadManagerTest {

    private val clock = Clock { 100L }
    private val dao = FakeDownloadDao()
    private val repository = DownloadRepository(dao, clock)
    private val activeJobs = DownloadActiveJobs()
    private val scheduler = RecordingScheduler()
    private val manager = DownloadManager(repository, activeJobs, scheduler, clock)

    @Test
    fun ensureRunningEnqueuesOnlyWhenActiveWorkExists() = runBlocking {
        repository.insertAll(
            listOf(
                downloadItemEntity(
                    id = "failed",
                    status = DownloadItemStatus.Failed,
                    errorKind = DownloadErrorKind.Offline.wireName,
                ),
            ),
        )
        manager.ensureRunning()
        delay(100)
        assertEquals(0, scheduler.enqueues)

        repository.insertAll(listOf(downloadItemEntity(id = "queued")))
        manager.ensureRunning()
        withTimeout(2_000) {
            while (scheduler.enqueues == 0) {
                delay(10)
            }
        }
        assertEquals(1, scheduler.enqueues)
    }

    @Test
    fun cancelItemStopsActivePipelineAndDeletesRow() = runBlocking {
        repository.insertAll(
            listOf(
                downloadItemEntity(
                    id = "active",
                    status = DownloadItemStatus.Downloading,
                ),
            ),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val job = scope.launch { awaitCancellation() }
        activeJobs.register("active", job)

        manager.cancelItem("active")

        assertTrue(job.isCancelled)
        assertNull(repository.getById("active"))
        scope.cancel()
    }

    private class RecordingScheduler : DownloadScheduler {
        var enqueues = 0
        var cancels = 0

        override fun enqueue() {
            enqueues++
        }

        override fun cancel() {
            cancels++
        }
    }
}
