package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.FakeDownloadDao
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRepositoryTest {

    private var now = 1_000L
    private val clock = Clock { now }
    private val dao = FakeDownloadDao()
    private val repository = DownloadRepository(dao, clock)

    @Test
    fun claimMovesNextQueuedItemToDownloading() = runBlocking {
        repository.insertAll(
            listOf(
                queuedItem("first", createdAt = 20L),
                queuedItem("second", createdAt = 10L),
            ),
        )

        val claimed = repository.claimNextQueued()

        assertEquals("second", claimed?.id)
        assertEquals(DownloadItemStatus.Downloading.wireName, claimed?.status)
        assertEquals(now, claimed?.startedAt)
        assertEquals(now, claimed?.updatedAt)
        assertEquals(DownloadItemStatus.Downloading.wireName, dao.items.getValue("second").status)
        assertEquals(DownloadItemStatus.Queued.wireName, dao.items.getValue("first").status)
    }

    @Test
    fun progressAndCompletionUpdateAndPruneRecentToTwenty() = runBlocking {
        repository.insertAll((1..25).map { index -> queuedItem("item-$index", createdAt = index.toLong()) })

        repeat(25) { index ->
            now = 2_000L + index
            val claimed = repository.claimNextQueued()!!
            repository.updateProgress(
                claimed.id,
                DownloadItemStatus.Converting,
                progress = 85,
                etaSeconds = 3L,
            )
            val converting = dao.items.getValue(claimed.id)
            assertEquals(DownloadItemStatus.Converting.wireName, converting.status)
            assertEquals(85, converting.progress)
            assertEquals(3L, converting.etaSeconds)
            repository.markCompleted(
                claimed.id,
                trackId = "track-$index",
                blobHash = "hash-$index",
                artworkHash = "art-$index",
            )
        }

        assertEquals(25, dao.items.values.count { it.status == "Completed" })
        val recent = repository.observeRecent().first()
        assertEquals(20, recent.size)
        assertEquals("item-25", recent.first().id)
        assertEquals("track-24", recent.first().trackId)
        assertEquals("hash-24", recent.first().blobHash)
        assertEquals("art-24", recent.first().artworkHash)
        assertEquals(100, recent.first().progress)
        assertNull(recent.first().etaSeconds)
        assertEquals(6, recent.last().id.removePrefix("item-").toInt())
    }

    @Test
    fun pruneCompletedKeepsTheCurrentBatchAndCapsOtherHistory() = runBlocking {
        repository.insertAll(
            (1..25).map { index ->
                queuedItem("old-$index", createdAt = index.toLong(), batchId = "old-batch")
            },
        )
        repeat(25) { index ->
            now = 2_000L + index
            val claimed = repository.claimNextQueued()!!
            repository.markCompleted(
                claimed.id,
                trackId = "track-${claimed.id}",
                blobHash = "hash-${claimed.id}",
                artworkHash = null,
            )
        }
        repository.insertAll(
            listOf(queuedItem("new", createdAt = 100L, batchId = "new-batch")),
        )
        now = 3_000L
        val newItem = repository.claimNextQueued()!!
        repository.markCompleted(
            newItem.id,
            trackId = "track-new",
            blobHash = "hash-new",
            artworkHash = null,
        )

        val completed = dao.items.values.filter { it.status == "Completed" }
        assertEquals(20, completed.size)
        assertTrue(completed.any { it.id == "new" })
        assertNull(dao.items["old-1"])
        assertTrue(completed.any { it.id == "old-7" })
        assertEquals(20, repository.observeRecent().first().size)
        assertEquals("new", repository.observeRecent().first().first().id)
    }

    @Test
    fun failedItemRetriesAndResetsState() = runBlocking {
        repository.insertAll(listOf(queuedItem("failed")))
        val claimed = repository.claimNextQueued()!!

        repository.updateProgress(claimed.id, DownloadItemStatus.Converting, 90, 1L)
        repository.markFailed(claimed.id, DownloadErrorKind.Offline)

        val failed = dao.items.getValue(claimed.id)
        assertEquals(DownloadItemStatus.Failed.wireName, failed.status)
        assertEquals(DownloadErrorKind.Offline.wireName, failed.errorKind)
        assertNull(failed.etaSeconds)

        assertTrue(repository.retry(claimed.id))
        val retried = dao.items.getValue(claimed.id)
        assertEquals(DownloadItemStatus.Queued.wireName, retried.status)
        assertEquals(0, retried.progress)
        assertNull(retried.errorKind)
        assertNull(retried.etaSeconds)
        assertNull(retried.startedAt)
        assertNull(retried.completedAt)

        assertFalse(repository.retry(claimed.id))
    }

    @Test
    fun deleteQueuedOrFailedOnlyDeletesThoseStates() = runBlocking {
        repository.insertAll(
            listOf(
                queuedItem("queued", DownloadItemStatus.Queued),
                queuedItem("failed", DownloadItemStatus.Failed),
                queuedItem("downloading", DownloadItemStatus.Downloading),
                queuedItem("completed", DownloadItemStatus.Completed),
            ),
        )

        assertTrue(repository.deleteQueuedOrFailed("queued"))
        assertTrue(repository.deleteQueuedOrFailed("failed"))
        assertFalse(repository.deleteQueuedOrFailed("downloading"))
        assertFalse(repository.deleteQueuedOrFailed("completed"))
        assertNull(repository.getById("queued"))
        assertNull(repository.getById("failed"))
        assertTrue(repository.getById("downloading") != null)
        assertTrue(repository.getById("completed") != null)
    }

    @Test
    fun resetInFlightOnlyResetsActivePipelineStates() = runBlocking {
        repository.insertAll(
            listOf(
                queuedItem("downloading", DownloadItemStatus.Downloading).copy(progress = 40, etaSeconds = 5L),
                queuedItem("converting", DownloadItemStatus.Converting).copy(progress = 85),
                queuedItem("importing", DownloadItemStatus.Importing).copy(progress = 96),
                queuedItem("queued", DownloadItemStatus.Queued).copy(progress = 10),
                queuedItem("failed", DownloadItemStatus.Failed).copy(errorKind = "Offline"),
                queuedItem("completed", DownloadItemStatus.Completed).copy(progress = 100),
            ),
        )
        now = 9_000L

        repository.resetInFlight()

        listOf("downloading", "converting", "importing").forEach { id ->
            val item = dao.items.getValue(id)
            assertEquals(DownloadItemStatus.Queued.wireName, item.status)
            assertEquals(0, item.progress)
            assertNull(item.etaSeconds)
            assertNull(item.errorKind)
            assertNull(item.startedAt)
            assertEquals(9_000L, item.updatedAt)
        }
        assertEquals(DownloadItemStatus.Queued.wireName, dao.items.getValue("queued").status)
        assertEquals(10, dao.items.getValue("queued").progress)
        assertEquals(DownloadItemStatus.Failed.wireName, dao.items.getValue("failed").status)
        assertEquals(DownloadItemStatus.Completed.wireName, dao.items.getValue("completed").status)
    }

    @Test
    fun clearRecentDeleteActiveAndHistoryCleanupWork() = runBlocking {
        repository.insertAll(
            listOf(
                queuedItem("completed-1", DownloadItemStatus.Completed).copy(trackId = "track-1"),
                queuedItem("completed-2", DownloadItemStatus.Completed).copy(trackId = "track-2"),
                queuedItem("queued", DownloadItemStatus.Queued).copy(trackId = "track-1"),
                queuedItem("failed", DownloadItemStatus.Failed).copy(trackId = "track-3"),
                queuedItem("downloading", DownloadItemStatus.Downloading).copy(trackId = "track-2"),
            ),
        )
        now = 7_000L

        repository.deleteHistoryForTracks(listOf("track-1"))
        assertNull(repository.getById("completed-1"))
        assertNull(repository.getById("queued"))
        assertTrue(repository.getById("completed-2") != null)

        repository.deleteActiveAndQueued()
        assertNull(repository.getById("failed"))
        assertNull(repository.getById("downloading"))
        assertTrue(repository.getById("completed-2") != null)

        repository.clearRecent()
        assertNull(repository.getById("completed-2"))
        assertTrue(dao.items.isEmpty())
        assertTrue(repository.observeActive().first().isEmpty())
    }

    private fun queuedItem(
        id: String,
        status: DownloadItemStatus = DownloadItemStatus.Queued,
        createdAt: Long = 100L,
        batchId: String = "batch-1",
    ): DownloadItemEntity = DownloadItemEntity(
        id = id,
        batchId = batchId,
        batchTotal = 1,
        youtubeId = "dQw4w9WgXcQ",
        sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
        kind = PreviewKind.Playlist.wireName,
        title = "Song",
        artist = "Artist",
        channel = "Channel",
        playlistTitle = "Playlist",
        playlistIndex = 2,
        durationMs = 1_000L,
        thumbnailUrl = null,
        format = DownloadFormat.Mp3.wireName,
        embedTags = false,
        status = status.wireName,
        createdAt = createdAt,
        updatedAt = createdAt,
    )
}
