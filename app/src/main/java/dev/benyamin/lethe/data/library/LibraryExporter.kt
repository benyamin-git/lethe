package dev.benyamin.lethe.data.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.tags.TagFileWriter
import dev.benyamin.lethe.data.tags.toNativeTags
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** A writable document tree, kept separate so tests can use a plain directory. */
interface SafExportTree {
    fun exists(relativePath: String): Boolean
    fun write(relativePath: String, mimeType: String, source: File)
}

fun interface SafExport {
    fun open(treeUri: Uri): SafExportTree
}

/**
 * Copies tracks into a user-picked folder. Tags and artwork are baked into each
 * copy; the library file is never modified.
 */
@Singleton
class LibraryExporter @Inject constructor(
    private val storage: LibraryStorage,
    private val trackDao: TrackDao,
    private val artworkRepository: ArtworkRepository,
    private val tagWriter: TagFileWriter,
    private val safExport: SafExport,
) {

    suspend fun export(
        treeUri: Uri,
        onProgress: (Int) -> Unit = {},
    ): ExportResult = withContext(Dispatchers.IO) {
        export(safExport.open(treeUri), onProgress)
    }

    internal suspend fun export(
        tree: SafExportTree,
        onProgress: (Int) -> Unit = {},
    ): ExportResult = withContext(Dispatchers.IO) {
        val failures = mutableListOf<ImportFailure>()
        val usedPaths = mutableSetOf<String>()
        var exported = 0

        trackDao.observeAll().first().forEach { track ->
            try {
                exportTrack(track, tree, usedPaths)
                exported++
                onProgress(exported)
            } catch (error: Exception) {
                failures += ImportFailure(
                    documentUri = track.relativePath,
                    reason = error.message ?: "Export failed",
                )
            }
        }

        ExportResult(exported = exported, failed = failures)
    }

    private fun exportTrack(
        track: TrackEntity,
        tree: SafExportTree,
        usedPaths: MutableSet<String>,
    ) {
        val source = storage.fileFor(track.relativePath)
        if (!source.isFile) {
            error("File not found")
        }
        val format = AudioFormat.fromWire(track.format)
            ?: AudioFormat.fromFileName(track.relativePath)
            ?: error("Unsupported audio format")
        val extension = track.relativePath.substringAfterLast('.', "").ifBlank {
            format.wireValue
        }
        val temporary = File(
            storage.musicDir.parentFile ?: storage.musicDir,
            ".lethe-export-${UUID.randomUUID()}.$extension",
        )
        try {
            source.copyTo(temporary, overwrite = true)
            val artwork = track.artworkHash?.let { hash ->
                artworkRepository.file(hash).takeIf { file -> file.isFile }?.readBytes()
            }
            if (!tagWriter.write(temporary, track.toNativeTags(artwork))) {
                error("Tag write failed")
            }
            tree.write(
                relativePath = uniquePath(track, extension, tree, usedPaths),
                mimeType = format.mimeType,
                source = temporary,
            )
        } finally {
            temporary.delete()
        }
    }

    private fun uniquePath(
        track: TrackEntity,
        extension: String,
        tree: SafExportTree,
        usedPaths: MutableSet<String>,
    ): String {
        val parent = track.relativePath.substringBeforeLast('/', "")
        val fallbackName = track.relativePath
            .substringAfterLast('/')
            .substringBeforeLast('.', track.title)
        val stem = LibraryPaths.sanitizeSegment(
            track.title.ifBlank { fallbackName },
        )
        fun path(counter: Int?): String {
            val name = if (counter == null) "$stem.$extension" else "$stem ($counter).$extension"
            return if (parent.isEmpty()) name else "$parent/$name"
        }

        var candidate = path(null)
        var counter = 2
        while (candidate in usedPaths || tree.exists(candidate)) {
            candidate = path(counter)
            counter++
        }
        usedPaths += candidate
        return candidate
    }
}

@Singleton
class AndroidSafExport @Inject constructor(
    @ApplicationContext private val context: Context,
) : SafExport {

    override fun open(treeUri: Uri): SafExportTree {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Cannot open the selected folder")
        return DocumentSafExportTree(context, root)
    }
}

private class DocumentSafExportTree(
    private val context: Context,
    private val root: DocumentFile,
) : SafExportTree {

    override fun exists(relativePath: String): Boolean {
        var current = root
        relativePath.split('/').filter { it.isNotBlank() }.forEach { name ->
            current = current.findFile(name) ?: return false
        }
        return current.isFile
    }

    override fun write(relativePath: String, mimeType: String, source: File) {
        val segments = relativePath.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) {
            error("Empty export path")
        }
        var directory = root
        segments.dropLast(1).forEach { name ->
            directory = directory.findFile(name)?.takeIf { it.isDirectory }
                ?: directory.createDirectory(name)
                ?: error("Cannot create folder $name")
        }
        val name = segments.last()
        val target = directory.findFile(name)
            ?: directory.createFile(mimeType, name)
            ?: error("Cannot create file $name")
        val output = context.contentResolver.openOutputStream(target.uri, "wt")
            ?: error("Cannot write file $name")
        output.use { stream ->
            source.inputStream().use { input -> input.copyTo(stream) }
        }
    }
}
