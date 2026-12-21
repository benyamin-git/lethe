package dev.benyamin.lethe.data.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

data class SafEntry(
    val documentUri: String,
    val relativePath: String,
    val displayName: String,
    val sizeBytes: Long,
)

interface SafDocumentTree {
    val rootName: String
    val entries: List<SafEntry>
    fun open(entry: SafEntry): InputStream
}

interface SafImport {
    fun open(treeUri: Uri): SafDocumentTree
    fun openFiles(uris: List<Uri>): SafDocumentTree
}

@Singleton
class AndroidSafImport @Inject constructor(
    @ApplicationContext context: Context,
) : SafImport {

    private val context: Context = context

    override fun open(treeUri: Uri): SafDocumentTree {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Cannot open the selected folder")
        return AndroidSafDocumentTree(context, root)
    }

    override fun openFiles(uris: List<Uri>): SafDocumentTree {
        val entries = uris.map { uri ->
            val document = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
            val name = document?.name?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: DEFAULT_FILE_NAME
            SafEntry(
                documentUri = uri.toString(),
                relativePath = name,
                displayName = name,
                sizeBytes = document?.length() ?: -1L,
            )
        }.sortedBy { it.displayName.lowercase() }
        return object : SafDocumentTree {
            override val rootName: String = DEFAULT_ROOT_NAME
            override val entries: List<SafEntry> = entries
            override fun open(entry: SafEntry): InputStream =
                context.contentResolver.openInputStream(entry.documentUri.toUri())
                    ?: error("Cannot read ${entry.displayName}")
        }
    }
}

private class AndroidSafDocumentTree(
    private val context: Context,
    private val root: DocumentFile,
) : SafDocumentTree {

    override val rootName: String =
        root.name?.takeIf { it.isNotBlank() } ?: DEFAULT_ROOT_NAME

    override val entries: List<SafEntry> = buildList {
        collect(root, parentPath = "", output = this)
    }

    override fun open(entry: SafEntry): InputStream =
        context.contentResolver.openInputStream(entry.documentUri.toUri())
            ?: error("Cannot read ${entry.displayName}")

    private fun collect(
        directory: DocumentFile,
        parentPath: String,
        output: MutableList<SafEntry>,
    ) {
        val children = runCatching { directory.listFiles() }
            .getOrDefault(emptyArray())
            .sortedBy { it.name.orEmpty().lowercase() }

        children.forEach { child ->
            val name = child.name ?: return@forEach
            val path = if (parentPath.isEmpty()) name else "$parentPath/$name"
            when {
                child.isDirectory -> collect(child, path, output)
                child.isFile -> output += SafEntry(
                    documentUri = child.uri.toString(),
                    relativePath = path,
                    displayName = name,
                    sizeBytes = child.length(),
                )
            }
        }
    }

}

private const val DEFAULT_ROOT_NAME = "Imported"
private const val DEFAULT_FILE_NAME = "audio"
