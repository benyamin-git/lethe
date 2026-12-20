package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.util.Clock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class DownloadQueueRunner @Inject constructor(
    private val repository: DownloadRepository,
    private val pipeline: DownloadPipeline,
    private val preflight: StoragePreflight,
    private val activeJobs: DownloadActiveJobs,
    private val storage: LibraryStorage,
    private val clock: Clock,
) {

    suspend fun run(onChanged: suspend () -> Unit) {
        repository.resetInFlight()
        clearWorkDir()
        val gate = Mutex()
        var stopped = false
        coroutineScope {
            val workers = List(MAX_CONCURRENT) {
                launch {
                    workerLoop(
                        gate = gate,
                        onChanged = onChanged,
                        isStopped = { stopped },
                        stop = { stopped = true },
                    )
                }
            }
            workers.joinAll()
        }
    }

    private suspend fun CoroutineScope.workerLoop(
        gate: Mutex,
        onChanged: suspend () -> Unit,
        isStopped: () -> Boolean,
        stop: () -> Unit,
    ) {
        while (currentCoroutineContext().isActive) {
            val item = gate.withLock {
                if (isStopped()) {
                    return@withLock null
                }
                if (!preflight.assess(0).canProceed) {
                    val next = repository.getNextQueued()
                    if (next != null) {
                        repository.markFailed(next.id, DownloadErrorKind.Storage)
                        stop()
                        onChanged()
                    }
                    return@withLock null
                }
                repository.claimNextQueued()
            } ?: return
            val itemJob = launch(start = CoroutineStart.LAZY) {
                processItem(item, onChanged)
            }
            activeJobs.register(item.id, itemJob)
            try {
                itemJob.start()
                itemJob.join()
            } finally {
                activeJobs.unregister(item.id)
            }
        }
    }

    private suspend fun processItem(
        item: dev.benyamin.lethe.data.db.entity.DownloadItemEntity,
        onChanged: suspend () -> Unit,
    ) {
        val outcome = try {
            pipeline.process(item) { status, progress, eta ->
                repository.updateProgress(item.id, status, progress, eta)
                onChanged()
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                repository.deleteById(item.id)
                onChanged()
            }
            throw cancelled
        } catch (failure: DownloadFailureException) {
            PipelineOutcome.Failed(failure.kind)
        } catch (_: Exception) {
            PipelineOutcome.Failed(DownloadErrorKind.Unknown)
        }
        when (outcome) {
            is PipelineOutcome.Completed -> {
                repository.markCompleted(
                    item.id,
                    outcome.trackId,
                    outcome.blobHash,
                    outcome.artworkHash,
                )
                onChanged()
            }
            is PipelineOutcome.Failed -> {
                repository.markFailed(item.id, outcome.error)
                onChanged()
            }
        }
    }

    private fun clearWorkDir() {
        val dir = storage.downloadWorkDir
        dir.listFiles()?.forEach { child -> child.deleteRecursively() }
        dir.mkdirs()
    }

    private companion object {
        const val MAX_CONCURRENT = 2
    }
}
