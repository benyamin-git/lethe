package dev.benyamin.lethe.data.library

import android.net.Uri
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.copyAndSha256
import dev.benyamin.lethe.util.sha256
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class ImportManager @Inject constructor(
    private val storage: LibraryStorage,
    private val artworkRepository: ArtworkRepository,
    private val tagReader: TagReader,
    private val trackDao: TrackDao,
    private val clock: Clock,
    private val safImport: SafImport,
    private val folderIndexer: FolderIndexer,
    private val rescanScheduler: RescanScheduler,
    private val uploadQueue: UploadQueue,
    private val syncTrigger: SyncTrigger,
) {

    suspend fun importTree(
        treeUri: Uri,
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportResult = withContext(Dispatchers.IO) {
        importTree(safImport.open(treeUri), onProgress)
    }

    suspend fun importFiles(
        uris: List<Uri>,
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportResult = withContext(Dispatchers.IO) {
        importTree(safImport.openFiles(uris), onProgress)
    }

    internal suspend fun importTree(
        tree: SafDocumentTree,
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportResult = withContext(Dispatchers.IO) {
        val rootName = tree.rootName.ifBlank { DEFAULT_ROOT_NAME }
        val audioEntries = tree.entries.filter {
            AudioFormat.fromFileName(it.displayName) != null
        }
        val failures = mutableListOf<ImportFailure>()
        var imported = 0
        var skipped = 0

        audioEntries.forEachIndexed { index, entry ->
            onProgress(
                ImportProgress(
                    copied = index,
                    total = audioEntries.size,
                    currentName = entry.displayName,
                ),
            )
            try {
                when (importEntry(tree, rootName, entry)) {
                    ImportOutcome.Imported -> imported++
                    ImportOutcome.Skipped -> skipped++
                }
            } catch (error: Exception) {
                failures += ImportFailure(
                    documentUri = entry.documentUri,
                    reason = error.message ?: "Import failed",
                )
            }
            onProgress(
                ImportProgress(
                    copied = index + 1,
                    total = audioEntries.size,
                    currentName = entry.displayName,
                ),
            )
        }

        folderIndexer.rebuild()
        rescanScheduler.enqueue()
        if (imported > 0) {
            // Imports start from the UI; keep the first big upload alive.
            syncTrigger.request(foreground = true)
        }

        ImportResult(imported = imported, skipped = skipped, failed = failures)
    }

    private suspend fun importEntry(
        tree: SafDocumentTree,
        rootName: String,
        entry: SafEntry,
    ): ImportOutcome {
        val format = AudioFormat.fromFileName(entry.displayName)
            ?: error("Unsupported audio format: ${entry.displayName}")
        val relativePath = LibraryPaths.libraryRelativePath(rootName, entry.relativePath)
        val directTarget = storage.fileFor(relativePath)
        directTarget.parentFile?.mkdirs()

        val temporary = File(
            directTarget.parentFile,
            ".${directTarget.name}.${UUID.randomUUID()}.part",
        )
        val hash = try {
            tree.open(entry).use { input -> copyAndSha256(input, temporary) }
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }

        if (trackDao.getAnyByBlobHash(hash) != null) {
            temporary.delete()
            return ImportOutcome.Skipped
        }

        if (directTarget.exists() && runCatching { sha256(directTarget) }.getOrNull() == hash) {
            temporary.delete()
            return ImportOutcome.Skipped
        }

        val destinationRelative = if (directTarget.exists()) {
            uniqueRelativePath(relativePath, hash)
        } else {
            relativePath
        }
        val destination = storage.fileFor(destinationRelative)
        destination.parentFile?.mkdirs()
        if (!temporary.renameTo(destination)) {
            temporary.copyTo(destination, overwrite = true)
            temporary.delete()
        }

        val tags = runCatching { tagReader.read(destination) }.getOrNull()
        val track = trackFromFile(
            file = destination,
            relativePath = destinationRelative,
            hash = hash,
            tags = tags,
            artworkHash = artworkRepository.importOrNull(tags?.artwork),
            now = clock.now(),
        )
        trackDao.upsert(track)
        uploadQueue.enqueue(track.id)
        return ImportOutcome.Imported
    }

    private fun uniqueRelativePath(relativePath: String, hash: String): String {
        val slash = relativePath.lastIndexOf('/')
        val dot = relativePath.lastIndexOf('.')
        val hasExtension = dot > slash + 1
        val stem = if (hasExtension) relativePath.substring(0, dot) else relativePath
        val extension = if (hasExtension) relativePath.substring(dot) else ""
        val suffix = hash.take(8)

        var candidate = "$stem ($suffix)$extension"
        var counter = 2
        while (storage.fileFor(candidate).exists()) {
            candidate = "$stem ($suffix-$counter)$extension"
            counter++
        }
        return candidate
    }

    private enum class ImportOutcome {
        Imported,
        Skipped,
    }

    private companion object {
        const val DEFAULT_ROOT_NAME = "Imported"
    }
}
