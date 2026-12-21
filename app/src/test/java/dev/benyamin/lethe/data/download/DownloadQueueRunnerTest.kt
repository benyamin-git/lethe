package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadQueueRunnerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val clock = Clock { NOW }

    @Test
    fun runsAtMostTwoPipelinesConcurrentlyAndCompletesQueue() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val active = AtomicInteger(0)
        val maxActive = AtomicInteger(0)
        val bothStarted = CompletableDeferred<Unit>()
        env.engine.behavior = { _, entry, workDir, callbacks ->
            val current = active.incrementAndGet()
            maxActive.updateAndGet { maxOf(it, current) }
            if (current == 2) {
                bothStarted.complete(Unit)
            }
            try {
                withTimeout(5_000) { bothStarted.await() }
                callbacks.onProgress(100, null)
                val file = File(workDir, "raw.webm").apply {
                    writeBytes(entry.youtubeId.toByteArray())
                }
                EngineDownload(
                    file = file,
                    title = entry.title,
                    artist = entry.artist,
                    durationMs = entry.durationMs,
                    thumbnailUrl = null,
                    uploadYear = 2024,
                )
            } finally {
                active.decrementAndGet()
            }
        }
        val items = (1..4).map { index ->
            downloadItemEntity(
                id = "item-$index",
                youtubeId = "youtube$index".padEnd(11, 'x'),
                createdAt = index.toLong(),
                batchTotal = 4,
            )
        }
        env.repository.insertAll(items)
        val runner = runner(env, freeBytes = Long.MAX_VALUE)
        var changes = 0

        runner.run { changes++ }

        assertEquals(4, env.engine.attempts)
        assertEquals(4, env.converter.calls.size)
        assertEquals(2, maxActive.get())
        assertTrue(env.downloadDao.items.values.all { it.status == "Completed" })
        assertTrue(env.repository.observeActive().first().isEmpty())
        assertTrue(changes > 0)
        assertTrue(env.storage.downloadWorkDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun storagePreflightFailsNextItemAndLeavesRestQueued() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        env.repository.insertAll(
            listOf(
                downloadItemEntity(id = "first", createdAt = 1L),
                downloadItemEntity(
                    id = "second",
                    youtubeId = "bbbbbbbbbbb",
                    createdAt = 2L,
                ),
            ),
        )
        val runner = runner(env, freeBytes = 0L)
        var changes = 0

        runner.run { changes++ }

        assertEquals(0, env.engine.attempts)
        assertEquals(DownloadItemStatus.Failed.wireName, env.downloadDao.items.getValue("first").status)
        assertEquals(
            DownloadErrorKind.Storage.wireName,
            env.downloadDao.items.getValue("first").errorKind,
        )
        assertEquals(DownloadItemStatus.Queued.wireName, env.downloadDao.items.getValue("second").status)
        assertTrue(changes > 0)
    }

    @Test
    fun failureMarksItemFailedAndQueueContinues() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        env.engine.behavior = { _, entry, workDir, _ ->
            if (entry.youtubeId == "aaaaaaaaaaa") {
                throw DownloadFailureException(DownloadErrorKind.Unavailable)
            }
            val file = File(workDir, "raw.webm").apply { writeBytes(entry.youtubeId.toByteArray()) }
            EngineDownload(file, entry.title, entry.artist, entry.durationMs, null, 2024)
        }
        env.repository.insertAll(
            listOf(
                downloadItemEntity(
                    id = "bad",
                    youtubeId = "aaaaaaaaaaa",
                    createdAt = 1L,
                ),
                downloadItemEntity(
                    id = "good",
                    youtubeId = "bbbbbbbbbbb",
                    createdAt = 2L,
                ),
            ),
        )
        val runner = runner(env, freeBytes = Long.MAX_VALUE)

        runner.run { }

        assertEquals(DownloadItemStatus.Failed.wireName, env.downloadDao.items.getValue("bad").status)
        assertEquals(
            DownloadErrorKind.Unavailable.wireName,
            env.downloadDao.items.getValue("bad").errorKind,
        )
        assertEquals(DownloadItemStatus.Completed.wireName, env.downloadDao.items.getValue("good").status)
        assertEquals(1, env.trackDao.storedById.size)
    }

    @Test
    fun perItemCancellationDeletesOnlyThatRowAndQueueContinues() = runBlocking {
        withTimeout(10_000) {
            val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
            val firstStarted = CompletableDeferred<Unit>()
            env.engine.behavior = { _, entry, workDir, _ ->
                if (entry.youtubeId == "aaaaaaaaaaa") {
                    firstStarted.complete(Unit)
                    awaitCancellation()
                }
                val file = File(workDir, "raw.webm").apply { writeBytes(entry.youtubeId.toByteArray()) }
                EngineDownload(file, entry.title, entry.artist, entry.durationMs, null, 2024)
            }
            env.repository.insertAll(
                listOf(
                    downloadItemEntity(
                        id = "first",
                        youtubeId = "aaaaaaaaaaa",
                        createdAt = 1L,
                    ),
                    downloadItemEntity(
                        id = "second",
                        youtubeId = "bbbbbbbbbbb",
                        createdAt = 2L,
                    ),
                ),
            )
            val activeJobs = DownloadActiveJobs()
            val runner = DownloadQueueRunner(
                repository = env.repository,
                pipeline = env.pipeline(),
                preflight = StoragePreflight(FreeSpace { Long.MAX_VALUE }),
                activeJobs = activeJobs,
                storage = env.storage,
                clock = clock,
            )
            val manager = DownloadManager(
                repository = env.repository,
                activeJobs = activeJobs,
                scheduler = object : dev.benyamin.lethe.work.DownloadScheduler {
                    override fun enqueue() = Unit
                    override fun cancel() = Unit
                },
                clock = clock,
            )
            val runJob = launch { runner.run { } }
            firstStarted.await()
            manager.cancelItem("first")
            runJob.join()

            assertNull(env.repository.getById("first"))
            assertEquals(
                DownloadItemStatus.Completed.wireName,
                env.repository.getById("second")?.status,
            )
        }
    }

    @Test
    fun externalCancellationPreservesRowAndResumesNextRun() = runBlocking {
        withTimeout(10_000) {
            val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
            val started = CompletableDeferred<Unit>()
            env.engine.behavior = { _, _, _, _ ->
                started.complete(Unit)
                awaitCancellation()
            }
            env.repository.insertAll(listOf(downloadItemEntity(id = "resume", createdAt = 1L)))
            val runner = runner(env, freeBytes = Long.MAX_VALUE)
            val runJob = launch { runner.run { } }
            started.await()
            runJob.cancelAndJoin()

            val preserved = env.repository.getById("resume")
            assertNotNull(preserved)
            assertEquals(DownloadItemStatus.Downloading.wireName, preserved?.status)

            env.engine.behavior = { _, entry, workDir, _ ->
                val file = File(workDir, "raw.webm").apply {
                    writeBytes(entry.youtubeId.toByteArray())
                }
                EngineDownload(file, entry.title, entry.artist, entry.durationMs, null, 2024)
            }
            runner.run { }

            assertEquals(
                DownloadItemStatus.Completed.wireName,
                env.repository.getById("resume")?.status,
            )
            assertEquals(1, env.trackDao.storedById.size)
        }
    }

    @Test
    fun startResetsInFlightRowsAndClearsStaleWorkDir() = runBlocking {
        val env = PipelineEnvironment(temporaryFolder.newFolder("library"), clock)
        val stale = File(env.storage.downloadWorkDir, "stale.bin").apply { writeBytes(byteArrayOf(1)) }
        val staleItemDir = File(env.storage.downloadWorkDir, "stale-item").apply { mkdirs() }
        File(staleItemDir, "partial").writeBytes(byteArrayOf(2))
        env.engine.behavior = { _, entry, workDir, _ ->
            assertFalse(File(env.storage.downloadWorkDir, "stale.bin").exists())
            assertFalse(File(env.storage.downloadWorkDir, "stale-item").exists())
            val file = File(workDir, "raw.webm").apply { writeBytes(entry.youtubeId.toByteArray()) }
            EngineDownload(file, entry.title, entry.artist, entry.durationMs, null, 2024)
        }
        env.repository.insertAll(
            listOf(
                downloadItemEntity(
                    id = "interrupted",
                    youtubeId = "aaaaaaaaaaa",
                    status = DownloadItemStatus.Downloading,
                    progress = 42,
                    startedAt = 50L,
                ),
            ),
        )

        runner(env, freeBytes = Long.MAX_VALUE).run { }

        assertFalse(stale.exists())
        assertFalse(staleItemDir.exists())
        assertEquals(DownloadItemStatus.Completed.wireName, env.downloadDao.items.getValue("interrupted").status)
        assertEquals(1, env.engine.attempts)
        assertEquals(1, env.trackDao.storedById.size)
    }

    private fun runner(env: PipelineEnvironment, freeBytes: Long): DownloadQueueRunner =
        DownloadQueueRunner(
            repository = env.repository,
            pipeline = env.pipeline(),
            preflight = StoragePreflight(FreeSpace { freeBytes }),
            activeJobs = DownloadActiveJobs(),
            storage = env.storage,
            clock = clock,
        )

    private companion object {
        const val NOW = 5_000L
    }
}
