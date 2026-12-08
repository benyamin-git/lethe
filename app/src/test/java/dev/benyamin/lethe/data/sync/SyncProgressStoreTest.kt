package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProgressStoreTest {

    private val dataStore = InMemoryPreferencesDataStore()
    private var now = 1_000L
    private val store = SyncProgressStore(
        dataStore = dataStore,
        json = Json { ignoreUnknownKeys = true },
        clock = Clock { now },
    )

    @Test
    fun startAndUploadArePersisted() = runBlocking {
        store.start()
        store.upload(filesDone = 3, filesTotal = 10, bytesDone = 300L, bytesTotal = 1_000L)

        val progress = store.progress.first()

        assertTrue(progress.running)
        assertEquals(SyncPhase.Pulling, progress.phase)
        assertEquals(3, progress.filesDone)
        assertEquals(10, progress.filesTotal)
        assertEquals(300L, progress.bytesDone)
        assertEquals(1_000L, progress.bytesTotal)
    }

    @Test
    fun finishedRunKeepsItsOutcome() = runBlocking {
        store.start()
        now = 2_000L
        store.finish(SyncOutcome.Success, message = null)

        val progress = store.progress.first()

        assertFalse(progress.running)
        assertEquals(SyncPhase.Finished, progress.phase)
        assertEquals(SyncOutcome.Success, progress.outcome)
        assertEquals(2_000L, progress.finishedAt)
        assertNotNull(progress.updatedAt)
    }

    @Test
    fun silentRunIsReportedAsInterrupted() = runBlocking {
        store.start()
        now += SYNC_STALE_AFTER_MS + 1

        val progress = store.progress.first()

        assertFalse(progress.running)
        assertEquals(SyncOutcome.Failure, progress.outcome)
    }
}
