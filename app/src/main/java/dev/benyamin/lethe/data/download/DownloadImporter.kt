package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.BlobHasher
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.uniqueRelativePath
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.tags.TagFileWriter
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.trackIdForSha256
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface ImportOutcome {
    data class Imported(
        val trackId: String,
        val blobHash: String,
        val artworkHash: String?,
    ) : ImportOutcome

    data class LinkedExisting(
        val trackId: String,
        val blobHash: String,
        val artworkHash: String?,
    ) : ImportOutcome

    data class Duplicate(val existingTrackId: String) : ImportOutcome
}

data class ImportRequest(
    val youtubeId: String,
    val metadata: DownloadTrackMetadata,
    val durationMs: Long,
    val format: DownloadFormat,
    val sourceFile: File,
    val thumbnailUrl: String?,
    val embedTags: Boolean,
    val relativePath: String,
)

@Singleton
class DownloadImporter @Inject constructor(
    private val storage: LibraryStorage,
    private val trackDao: TrackDao,
    private val tagReader: TagReader,
    private val artworkRepository: ArtworkRepository,
    private val thumbnailFetcher: ThumbnailFetcher,
    private val fileWriter: TagFileWriter,
    private val blobHasher: BlobHasher,
    private val folderIndexer: FolderIndexer,
    private val uploadQueue: UploadQueue,
    private val syncTrigger: SyncTrigger,
    private val clock: Clock,
    private val preflight: StoragePreflight,
) {

    private val importMutex = Mutex()

    suspend fun import(request: ImportRequest): ImportOutcome = withContext(Dispatchers.IO) {
        val artworkBytes = request.thumbnailUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { url ->
                runCatching { thumbnailFetcher.fetch(url) }.getOrNull()
            }

        if (request.embedTags) {
            val written = runCatching {
                fileWriter.write(request.sourceFile, request.metadata.toNativeTags(artworkBytes))
            }.getOrDefault(false)
            if (!written) {
                val kind = if (preflight.assess(0).canProceed) {
                    DownloadErrorKind.Conversion
                } else {
                    DownloadErrorKind.Storage
                }
                throw DownloadFailureException(kind)
            }
        }

        val hash = blobHasher.hash(request.sourceFile)
        val now = clock.now()
        importMutex.withLock {
            val existing = trackDao.getAnyByBlobHash(hash)
            if (existing != null) {
                val existingYouTubeId = existing.youtubeId
                if (existingYouTubeId.isNullOrBlank()) {
                    trackDao.upsert(
                        existing.copy(
                            youtubeId = request.youtubeId,
                            updatedAt = now,
                            dirty = true,
                        ),
                    )
                    uploadQueue.enqueue(existing.id)
                    syncTrigger.request(foreground = false)
                    return@withLock ImportOutcome.LinkedExisting(
                        existing.id,
                        existing.blobHash ?: hash,
                        existing.artworkHash,
                    )
                }
                if (existingYouTubeId == request.youtubeId) {
                    return@withLock ImportOutcome.LinkedExisting(
                        existing.id,
                        existing.blobHash ?: hash,
                        existing.artworkHash,
                    )
                }
                return@withLock ImportOutcome.Duplicate(existing.id)
            }

            val artworkHash = runCatching { artworkRepository.importOrNull(artworkBytes) }
                .getOrNull()
            val tags = runCatching { tagReader.read(request.sourceFile) }.getOrNull()
            val destinationRelative = if (storage.fileFor(request.relativePath).exists()) {
                uniqueRelativePath(storage, request.relativePath, hash)
            } else {
                request.relativePath
            }
            val destination = storage.fileFor(destinationRelative)
            try {
                destination.parentFile?.mkdirs()
                if (!request.sourceFile.renameTo(destination)) {
                    request.sourceFile.copyTo(destination, overwrite = true)
                    request.sourceFile.delete()
                }
            } catch (error: Exception) {
                throw DownloadFailureException(DownloadErrorKind.Storage, error)
            }

            val format = AudioFormat.fromFileName(destinationRelative)?.wireValue
                ?: request.format.wireName
            val track = TrackEntity(
                id = trackIdForSha256(hash),
                title = request.metadata.title,
                artist = request.metadata.artist,
                album = request.metadata.album,
                albumArtist = request.metadata.albumArtist,
                year = request.metadata.year,
                trackNo = request.metadata.trackNo,
                discNo = null,
                genre = null,
                composer = null,
                comment = null,
                durationMs = tags?.durationMs?.takeIf { it > 0 } ?: request.durationMs,
                format = format,
                sampleRate = tags?.sampleRate,
                channels = tags?.channels,
                bitRate = tags?.bitRate,
                relativePath = destinationRelative,
                filePath = destination.absolutePath,
                fileSize = destination.length(),
                blobHash = hash,
                artworkHash = artworkHash,
                importedAt = now,
                addedAt = now,
                updatedAt = now,
                lastPlayedAt = null,
                baseRevision = null,
                dirty = true,
                deletedAt = null,
                youtubeId = request.youtubeId,
            )
            trackDao.upsert(track)
            uploadQueue.enqueue(track.id)
            syncTrigger.request(foreground = false)
            folderIndexer.rebuild()
            ImportOutcome.Imported(track.id, hash, artworkHash)
        }
    }
}
