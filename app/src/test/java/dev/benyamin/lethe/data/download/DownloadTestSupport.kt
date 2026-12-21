package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeDownloadDao
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.artwork.ArtworkProcessor
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.library.BlobHasher
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.sync.BlobUploader
import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.TransferResult
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.tags.NativeTags
import dev.benyamin.lethe.data.tags.TagFileWriter
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.util.Clock
import java.io.File

internal class DownloadTestStorage(root: File) : LibraryStorage {
    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }
    override val downloadWorkDir: File = File(root, "download-work").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}

internal class FakeThumbnailFetcher(
    var bytes: ByteArray? = null,
    var failure: Exception? = null,
) : ThumbnailFetcher {
    var requestedUrl: String? = null

    override suspend fun fetch(url: String): ByteArray? {
        requestedUrl = url
        failure?.let { throw it }
        return bytes
    }
}

internal class RecordingTagWriter : TagFileWriter {
    var succeed = true
    val calls = mutableListOf<Pair<File, NativeTags>>()

    override fun write(file: File, tags: NativeTags): Boolean {
        calls += file to tags
        return succeed
    }
}

internal class FakeDownloadEngine(
    var behavior: suspend (
        attempt: Int,
        entry: PreviewEntry,
        workingDir: File,
        callbacks: EngineCallbacks,
    ) -> EngineDownload = { _, _, _, _ -> error("FakeDownloadEngine not configured") },
) : TrackDownloadEngine {
    var attempts = 0

    override suspend fun download(
        link: ValidYouTubeLink,
        entry: PreviewEntry,
        workingDir: File,
        callbacks: EngineCallbacks,
    ): EngineDownload {
        attempts++
        return behavior(attempts, entry, workingDir, callbacks)
    }
}

internal class FakeAudioConverter(
    var outputExtension: String = "mp3",
    var failure: DownloadFailureException? = null,
) : AudioConverter {
    val calls = mutableListOf<DownloadFormat>()

    override suspend fun convert(
        input: File,
        format: DownloadFormat,
        durationMs: Long,
        workingDir: File,
        onProgress: (Int) -> Unit,
    ): File {
        calls += format
        failure?.let { throw it }
        onProgress(50)
        onProgress(100)
        return File(workingDir, "converted.$outputExtension").apply {
            writeBytes("converted ${workingDir.name}".toByteArray())
        }
    }
}

internal class PipelineEnvironment(
    root: File,
    private val clock: Clock,
) {
    val storage = DownloadTestStorage(root)
    val trackDao = FakeTrackDao()
    val downloadDao = FakeDownloadDao()
    val repository = DownloadRepository(downloadDao, clock)
    val thumbnailFetcher = FakeThumbnailFetcher()
    val tagWriter = RecordingTagWriter()
    val uploadQueue = UploadQueue(
        trackDao = trackDao,
        exclusionDao = FakeExclusionDao(),
        storage = storage,
        uploader = BlobUploader { hash, _, _ -> TransferResult.Success(hash, 0) },
    )
    val importer = DownloadImporter(
        storage = storage,
        trackDao = trackDao,
        tagReader = TagReader { null },
        artworkRepository = ArtworkRepository(storage, ArtworkProcessor()),
        thumbnailFetcher = thumbnailFetcher,
        fileWriter = tagWriter,
        blobHasher = BlobHasher(),
        folderIndexer = FolderIndexer(trackDao, FakeFolderDao()),
        uploadQueue = uploadQueue,
        syncTrigger = SyncTrigger { _ -> },
        clock = clock,
        preflight = StoragePreflight(FreeSpace { Long.MAX_VALUE }),
    )
    val engine = FakeDownloadEngine()
    val converter = FakeAudioConverter()

    fun pipeline(retryDelayMs: Long = 1L): DownloadPipeline = DownloadPipeline(
        engine = engine,
        converter = converter,
        importer = importer,
        repository = repository,
        storage = storage,
        trackDao = trackDao,
        clock = clock,
        retryDelayMs = retryDelayMs,
    )
}

internal fun downloadItemEntity(
    id: String = "item-1",
    status: DownloadItemStatus = DownloadItemStatus.Queued,
    youtubeId: String = "dQw4w9WgXcQ",
    sourceUrl: String = "https://www.youtube.com/watch?v=$youtubeId",
    kind: PreviewKind = PreviewKind.Playlist,
    title: String = "Song",
    artist: String = "Artist",
    channel: String = "Channel",
    playlistTitle: String? = "Playlist",
    playlistIndex: Int? = 2,
    durationMs: Long = 1_000L,
    thumbnailUrl: String? = null,
    format: DownloadFormat = DownloadFormat.Mp3,
    embedTags: Boolean = false,
    batchId: String = "batch-1",
    batchTotal: Int = 1,
    createdAt: Long = 100L,
    progress: Int = 0,
    etaSeconds: Long? = null,
    errorKind: String? = null,
    trackId: String? = null,
    blobHash: String? = null,
    artworkHash: String? = null,
    startedAt: Long? = null,
    completedAt: Long? = null,
    updatedAt: Long = createdAt,
) = DownloadItemEntity(
    id = id,
    batchId = batchId,
    batchTotal = batchTotal,
    youtubeId = youtubeId,
    sourceUrl = sourceUrl,
    kind = kind.wireName,
    title = title,
    artist = artist,
    channel = channel,
    playlistTitle = playlistTitle,
    playlistIndex = playlistIndex,
    durationMs = durationMs,
    thumbnailUrl = thumbnailUrl,
    format = format.wireName,
    embedTags = embedTags,
    status = status.wireName,
    progress = progress,
    etaSeconds = etaSeconds,
    errorKind = errorKind,
    trackId = trackId,
    blobHash = blobHash,
    artworkHash = artworkHash,
    createdAt = createdAt,
    startedAt = startedAt,
    completedAt = completedAt,
    updatedAt = updatedAt,
)
