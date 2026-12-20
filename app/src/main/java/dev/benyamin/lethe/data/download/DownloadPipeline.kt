package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.util.Clock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface PipelineOutcome {
    data class Completed(
        val trackId: String,
        val blobHash: String?,
        val artworkHash: String?,
    ) : PipelineOutcome

    data class Failed(val error: DownloadErrorKind) : PipelineOutcome
}

@Singleton
class DownloadPipeline @Inject constructor(
    private val engine: TrackDownloadEngine,
    private val converter: AudioConverter,
    private val importer: DownloadImporter,
    private val repository: DownloadRepository,
    private val storage: LibraryStorage,
    private val trackDao: TrackDao,
    private val clock: Clock,
) {
    private var retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS

    constructor(
        engine: TrackDownloadEngine,
        converter: AudioConverter,
        importer: DownloadImporter,
        repository: DownloadRepository,
        storage: LibraryStorage,
        trackDao: TrackDao,
        clock: Clock,
        retryDelayMs: Long,
    ) : this(engine, converter, importer, repository, storage, trackDao, clock) {
        this.retryDelayMs = retryDelayMs
    }

    suspend fun process(
        item: DownloadItemEntity,
        onProgress: suspend (DownloadItemStatus, Int, Long?) -> Unit,
    ): PipelineOutcome = withContext(Dispatchers.IO) {
        val existing = trackDao.getLiveByYouTubeId(item.youtubeId)
        if (existing != null) {
            return@withContext PipelineOutcome.Completed(
                existing.id,
                existing.blobHash,
                existing.artworkHash,
            )
        }

        val workDir = File(storage.downloadWorkDir, item.id)
        resetWorkDir(workDir)
        try {
            coroutineScope {
                val updates = Channel<ProgressUpdate>(Channel.CONFLATED)
                val collector = launch {
                    for (update in updates) {
                        onProgress(update.status, update.progress, update.etaSeconds)
                    }
                }
                fun report(
                    status: DownloadItemStatus,
                    progress: Int,
                    etaSeconds: Long? = null,
                ) {
                    updates.trySend(
                        ProgressUpdate(
                            status = status,
                            progress = progress.coerceIn(0, 100),
                            etaSeconds = etaSeconds,
                        ),
                    )
                }

                try {
                    val format = DownloadFormat.fromWire(item.format)
                        ?: throw DownloadFailureException(DownloadErrorKind.Unknown)
                    val kind = PreviewKind.fromWire(item.kind)
                        ?: throw DownloadFailureException(DownloadErrorKind.Unknown)
                    val link = YouTubeLinks.parse(item.sourceUrl)
                        ?: ValidYouTubeLink.Video(
                            item.youtubeId,
                            "https://www.youtube.com/watch?v=${item.youtubeId}",
                        )
                    val entry = PreviewEntry(
                        youtubeId = item.youtubeId,
                        title = item.title,
                        artist = item.artist,
                        durationMs = item.durationMs,
                        playlistIndex = item.playlistIndex,
                    )
                    val job = coroutineContext[Job]
                    val callbacks = EngineCallbacks(
                        progress = { percent, eta ->
                            report(
                                DownloadItemStatus.Downloading,
                                percent * DOWNLOAD_PERCENT_MAX / 100,
                                eta,
                            )
                        },
                        cancelled = { job?.isActive == false },
                    )
                    report(DownloadItemStatus.Downloading, 0)

                    val download = downloadWithRetry(
                        engine = engine,
                        link = link,
                        entry = entry,
                        workDir = workDir,
                        callbacks = callbacks,
                    )

                    val durationMs = download.durationMs.takeIf { it > 0 } ?: item.durationMs
                    report(DownloadItemStatus.Converting, DOWNLOAD_PERCENT_MAX)
                    val converted = converter.convert(
                        input = download.file,
                        format = format,
                        durationMs = durationMs,
                        workingDir = workDir,
                        onProgress = { percent ->
                            report(
                                DownloadItemStatus.Converting,
                                DOWNLOAD_PERCENT_MAX +
                                    percent.coerceIn(0, 100) *
                                    (CONVERSION_PERCENT_MAX - DOWNLOAD_PERCENT_MAX) / 100,
                            )
                        },
                    )
                    val title = download.title.ifBlank { item.title }
                    val relativePath = DownloadPaths.relativePath(
                        kind = kind,
                        playlistTitle = item.playlistTitle,
                        channel = item.channel,
                        playlistIndex = item.playlistIndex,
                        title = item.title,
                        extension = converted.extension.lowercase(),
                    )
                    val artistCandidate = download.artist.ifBlank { item.artist }
                    val metadata = downloadTrackMetadata(
                        kind = kind,
                        playlistTitle = item.playlistTitle,
                        channel = item.channel,
                        entryTitle = title,
                        entryArtist = artistCandidate.takeIf { it.isNotBlank() },
                        playlistIndex = item.playlistIndex,
                        uploadYear = download.uploadYear,
                        youtubeId = item.youtubeId,
                    )
                    report(DownloadItemStatus.Importing, CONVERSION_PERCENT_MAX)
                    val outcome = importer.import(
                        ImportRequest(
                            youtubeId = item.youtubeId,
                            metadata = metadata,
                            durationMs = durationMs,
                            format = format,
                            sourceFile = converted,
                            thumbnailUrl = download.thumbnailUrl ?: item.thumbnailUrl,
                            embedTags = item.embedTags,
                            relativePath = relativePath,
                        ),
                    )
                    when (outcome) {
                        is ImportOutcome.Imported -> {
                            report(DownloadItemStatus.Importing, 100)
                            PipelineOutcome.Completed(
                                outcome.trackId,
                                outcome.blobHash,
                                outcome.artworkHash,
                            )
                        }
                        is ImportOutcome.LinkedExisting -> {
                            report(DownloadItemStatus.Importing, 100)
                            PipelineOutcome.Completed(
                                outcome.trackId,
                                outcome.blobHash,
                                outcome.artworkHash,
                            )
                        }
                        is ImportOutcome.Duplicate -> PipelineOutcome.Failed(
                            DownloadErrorKind.Duplicate,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: DownloadFailureException) {
                    PipelineOutcome.Failed(failure.kind)
                } catch (_: Exception) {
                    PipelineOutcome.Failed(DownloadErrorKind.Unknown)
                } finally {
                    updates.close()
                    withContext(NonCancellable) {
                        collector.join()
                    }
                }
            }
        } finally {
            withContext(NonCancellable) {
                workDir.deleteRecursively()
            }
        }
    }

    private suspend fun downloadWithRetry(
        engine: TrackDownloadEngine,
        link: ValidYouTubeLink,
        entry: PreviewEntry,
        workDir: File,
        callbacks: EngineCallbacks,
    ): EngineDownload {
        return try {
            engine.download(link, entry, workDir, callbacks)
        } catch (failure: DownloadFailureException) {
            if (failure.kind != DownloadErrorKind.Offline) {
                throw failure
            }
            delay(retryDelayMs)
            resetWorkDir(workDir)
            try {
                engine.download(link, entry, workDir, callbacks)
            } catch (second: DownloadFailureException) {
                throw second
            }
        }
    }

    private fun resetWorkDir(workDir: File) {
        workDir.deleteRecursively()
        workDir.mkdirs()
    }

    private data class ProgressUpdate(
        val status: DownloadItemStatus,
        val progress: Int,
        val etaSeconds: Long?,
    )

    private companion object {
        const val DEFAULT_RETRY_DELAY_MS = 2_000L
        const val DOWNLOAD_PERCENT_MAX = 80
        const val CONVERSION_PERCENT_MAX = 95
    }
}
