package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadPipelineTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val now = 5_000L
    private val clock = Clock { now }

    @Test
    fun downloadsConvertsImportsAndReportsOrderedProgress() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val item = downloadItemEntity(
            id = "item-1",
            embedTags = true,
            thumbnailUrl = "https://i.ytimg.com/vi/dQw4w9WgXcQ/default.jpg",
        )
        env.repository.insertAll(listOf(item))
        val claimed = env.repository.claimNextQueued()!!
        env.engine.behavior = { _, entry, workDir, callbacks ->
            callbacks.onProgress(50, 12L)
            callbacks.onProgress(100, null)
            val file = File(workDir, "raw.webm").apply { writeBytes("raw audio".toByteArray()) }
            EngineDownload(
                file = file,
                title = entry.title,
                artist = entry.artist,
                durationMs = 1_000L,
                thumbnailUrl = null,
                uploadYear = 2024,
            )
        }
        val progress = mutableListOf<Triple<DownloadItemStatus, Int, Long?>>()

        val outcome = env.pipeline().process(claimed) { status, percent, eta ->
            progress += Triple(status, percent, eta)
        }

        assertTrue(outcome is PipelineOutcome.Completed)
        outcome as PipelineOutcome.Completed
        val expectedHash = sha256("converted item-1".toByteArray())
        assertEquals(expectedHash, outcome.blobHash)
        assertEquals(
            "Downloads/Playlist/02 - Song.mp3",
            env.trackDao.storedById.getValue(outcome.trackId).relativePath,
        )
        assertEquals(DownloadFormat.Mp3, env.converter.calls.single())
        assertEquals("Song", env.trackDao.storedById.getValue(outcome.trackId).title)
        assertEquals(1_000L, env.trackDao.storedById.getValue(outcome.trackId).durationMs)
        assertEquals("dQw4w9WgXcQ", env.trackDao.storedById.getValue(outcome.trackId).youtubeId)
        assertTrue(env.tagWriter.calls.isNotEmpty())
        assertTrue(progress.first().first == DownloadItemStatus.Downloading)
        assertTrue(progress.any { it.first == DownloadItemStatus.Converting })
        assertTrue(progress.any { it.first == DownloadItemStatus.Importing })
        assertTrue(progress.any { it.first == DownloadItemStatus.Downloading && it.second == 40 })
        assertTrue(progress.any { it.first == DownloadItemStatus.Converting && it.second == 87 })
        assertEquals(100, progress.last().second)
        assertFalse(File(env.storage.downloadWorkDir, item.id).exists())
    }

    @Test
    fun offlineDownloadRetriesOnceThenSucceeds() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val item = downloadItemEntity(id = "retry")
        env.repository.insertAll(listOf(item))
        val claimed = env.repository.claimNextQueued()!!
        env.engine.behavior = { attempt, entry, workDir, _ ->
            if (attempt == 1) {
                throw DownloadFailureException(DownloadErrorKind.Offline)
            }
            val file = File(workDir, "raw.webm").apply { writeBytes("raw audio".toByteArray()) }
            EngineDownload(file, entry.title, entry.artist, entry.durationMs, null, 2024)
        }

        val outcome = env.pipeline(retryDelayMs = 1L).process(claimed) { _, _, _ -> }

        assertTrue(outcome is PipelineOutcome.Completed)
        assertEquals(2, env.engine.attempts)
        assertEquals(1, env.trackDao.storedById.size)
    }

    @Test
    fun offlineDownloadFailsAfterOneRetry() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val item = downloadItemEntity(id = "offline")
        env.repository.insertAll(listOf(item))
        val claimed = env.repository.claimNextQueued()!!
        env.engine.behavior = { _, _, _, _ ->
            throw DownloadFailureException(DownloadErrorKind.Offline)
        }

        val outcome = env.pipeline(retryDelayMs = 1L).process(claimed) { _, _, _ -> }

        assertEquals(PipelineOutcome.Failed(DownloadErrorKind.Offline), outcome)
        assertEquals(2, env.engine.attempts)
        assertTrue(env.trackDao.storedById.isEmpty())
        assertFalse(File(env.storage.downloadWorkDir, item.id).exists())
    }

    @Test
    fun duplicateImportReturnsFailedDuplicate() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val item = downloadItemEntity(id = "duplicate")
        val convertedHash = sha256("converted duplicate".toByteArray())
        env.trackDao.upsert(
            trackEntity(id = "existing", filePath = "/music/existing.mp3").copy(
                blobHash = convertedHash,
                youtubeId = "otherYoutubeId",
            ),
        )
        env.repository.insertAll(listOf(item))
        val claimed = env.repository.claimNextQueued()!!
        env.engine.behavior = { _, entry, workDir, _ ->
            val file = File(workDir, "raw.webm").apply { writeBytes("raw audio".toByteArray()) }
            EngineDownload(file, entry.title, entry.artist, entry.durationMs, null, 2024)
        }

        val outcome = env.pipeline().process(claimed) { _, _, _ -> }

        assertEquals(PipelineOutcome.Failed(DownloadErrorKind.Duplicate), outcome)
    }

    @Test
    fun existingLiveYoutubeIdCompletesWithoutDownloading() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        env.trackDao.upsert(
            trackEntity(id = "existing", filePath = "/music/existing.mp3").copy(
                blobHash = "existing-hash",
                artworkHash = "existing-art",
                youtubeId = "dQw4w9WgXcQ",
            ),
        )
        val item = downloadItemEntity(id = "already-in-library")
        env.repository.insertAll(listOf(item))
        val claimed = env.repository.claimNextQueued()!!

        val outcome = env.pipeline().process(claimed) { _, _, _ -> }

        assertEquals(
            PipelineOutcome.Completed("existing", "existing-hash", "existing-art"),
            outcome,
        )
        assertEquals(0, env.engine.attempts)
        assertTrue(env.converter.calls.isEmpty())
        assertTrue(env.trackDao.storedById.size == 1)
    }

    @Test
    fun conversionFailureReturnsFailedConversionAndCleansWorkDir() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val item = downloadItemEntity(id = "bad-conversion")
        env.repository.insertAll(listOf(item))
        val claimed = env.repository.claimNextQueued()!!
        env.engine.behavior = { _, entry, workDir, _ ->
            val file = File(workDir, "raw.webm").apply { writeBytes("raw audio".toByteArray()) }
            EngineDownload(file, entry.title, entry.artist, entry.durationMs, null, 2024)
        }
        env.converter.failure = DownloadFailureException(DownloadErrorKind.Conversion)

        val outcome = env.pipeline().process(claimed) { _, _, _ -> }

        assertEquals(PipelineOutcome.Failed(DownloadErrorKind.Conversion), outcome)
        assertTrue(env.trackDao.storedById.isEmpty())
        assertFalse(File(env.storage.downloadWorkDir, item.id).exists())
    }

    @Test
    fun originalFormatKeepsConvertedExtensionAndFileFormat() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val item = downloadItemEntity(
            id = "original",
            kind = PreviewKind.Video,
            format = DownloadFormat.Original,
            playlistTitle = null,
            playlistIndex = null,
            title = "Lossless",
        )
        env.repository.insertAll(listOf(item))
        val claimed = env.repository.claimNextQueued()!!
        env.converter.outputExtension = "m4a"
        env.engine.behavior = { _, entry, workDir, _ ->
            val file = File(workDir, "raw.webm").apply { writeBytes("raw audio".toByteArray()) }
            EngineDownload(file, entry.title, entry.artist, entry.durationMs, null, null)
        }

        val outcome = env.pipeline().process(claimed) { _, _, _ -> }

        assertTrue(outcome is PipelineOutcome.Completed)
        val track = env.trackDao.storedById.values.single()
        assertEquals("Downloads/Channel/Lossless.m4a", track.relativePath)
        assertEquals("m4a", track.format)
        assertEquals(DownloadFormat.Original, env.converter.calls.single())
    }

    @Test
    fun cancellationPropagatesAndCleansWorkDir() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val item = downloadItemEntity(id = "cancelled")
        env.repository.insertAll(listOf(item))
        val claimed = env.repository.claimNextQueued()!!
        val started = CompletableDeferred<Unit>()
        env.engine.behavior = { _, _, _, _ ->
            started.complete(Unit)
            delay(10_000)
            error("unreachable")
        }
        var cancelled = false

        val job = launch {
            try {
                env.pipeline().process(claimed) { _, _, _ -> }
            } catch (expected: CancellationException) {
                cancelled = true
                throw expected
            }
        }
        started.await()
        job.cancel()
        job.join()

        assertTrue(cancelled)
        assertNotNull(env.repository.getById(claimed.id))
        assertFalse(File(env.storage.downloadWorkDir, item.id).exists())
    }
}
