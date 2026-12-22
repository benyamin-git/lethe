package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.util.Clock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MoveResult(
    val moved: Int,
    val skipped: Int,
    val failed: Int,
)

/**
 * Normalizes a folder path typed in the move sheet. Blank input and parent
 * segments are rejected; each valid segment is sanitized like an import name.
 */
fun normalizeMoveDestination(raw: String): String? {
    val segments = raw.replace('\\', '/')
        .trim()
        .split('/')
        .map { segment -> segment.trim() }
        .filter { segment -> segment.isNotEmpty() }
    if (segments.isEmpty()) {
        return null
    }
    if (segments.any { segment -> segment == "." || segment == ".." }) {
        return null
    }
    return segments.joinToString("/") { segment -> LibraryPaths.sanitizeSegment(segment) }
}

/**
 * Moves library tracks between folders. Files are renamed inside app-managed
 * storage and their rows become dirty so the new relative path syncs; tracks
 * that are not downloaded yet just adopt the new planned path. When a folder
 * was selected, its tracks keep their subtree below the destination.
 */
@Singleton
class MoveManager @Inject constructor(
    private val trackDao: TrackDao,
    private val storage: LibraryStorage,
    private val folderIndexer: FolderIndexer,
    private val clock: Clock,
) {

    suspend fun move(
        trackIds: Collection<String>,
        destinationFolder: String,
        sourceFolders: Collection<String> = emptyList(),
    ): MoveResult = withContext(Dispatchers.IO) {
        val destination = normalizeMoveDestination(destinationFolder)
            ?: return@withContext MoveResult(moved = 0, skipped = 0, failed = trackIds.size)
        val ids = trackIds.distinct()
        if (ids.isEmpty()) {
            return@withContext MoveResult(moved = 0, skipped = 0, failed = 0)
        }
        val tracks = ids.mapNotNull { id -> trackDao.getById(id) }
        if (tracks.isEmpty()) {
            return@withContext MoveResult(moved = 0, skipped = 0, failed = 0)
        }
        val selectedFolders = sourceFolders
            .mapNotNull(::normalizeMoveDestination)
            .distinct()
        val folders = selectedFolders
            .filterNot { folder ->
                selectedFolders.any { other ->
                    other != folder && folder.startsWith("$other/")
                }
            }
            .sortedByDescending { folder -> folder.length }
        val usedPaths = trackDao.getRelativePaths()
            .map { path -> path.replace('\\', '/') }
            .toMutableSet()
        val now = clock.now()
        var moved = 0
        var skipped = 0
        var failed = 0

        for (track in tracks) {
            val currentPath = track.relativePath.replace('\\', '/').trim().trimStart('/')
            val matchedFolder = folders.firstOrNull { folder ->
                currentPath.startsWith("$folder/")
            }
            if (
                matchedFolder != null &&
                (destination == matchedFolder || destination.startsWith("$matchedFolder/"))
            ) {
                skipped++
                continue
            }
            val candidate = destinationPath(
                track = track,
                currentPath = currentPath,
                destination = destination,
                matchedFolder = matchedFolder,
            )
            if (candidate == currentPath) {
                skipped++
                continue
            }
            if (
                candidate.isBlank() ||
                candidate.startsWith("/") ||
                candidate.split('/').any { segment ->
                    segment.isBlank() || segment == "." || segment == ".."
                }
            ) {
                failed++
                continue
            }
            val targetRelative = uniqueRelativePath(candidate, usedPaths)
            val source = localSource(track)
            val target = storage.fileFor(targetRelative)
            if (!isInsideMusicDir(target)) {
                failed++
                continue
            }
            if (source != null) {
                val movedFile = runCatching {
                    target.parentFile?.mkdirs()
                    if (target.exists()) {
                        false
                    } else if (source.renameTo(target)) {
                        true
                    } else {
                        source.copyTo(target, overwrite = false)
                        source.delete()
                    }
                }.getOrDefault(false)
                if (!movedFile) {
                    failed++
                    continue
                }
                pruneEmptyParents(source.parentFile)
            }
            trackDao.upsert(
                track.copy(
                    relativePath = targetRelative,
                    filePath = if (source != null) target.absolutePath else "",
                    updatedAt = now,
                    dirty = true,
                ),
            )
            usedPaths.remove(currentPath)
            usedPaths.add(targetRelative)
            moved++
        }

        if (moved > 0) {
            folderIndexer.rebuild()
        }
        MoveResult(moved = moved, skipped = skipped, failed = failed)
    }

    private fun destinationPath(
        track: TrackEntity,
        currentPath: String,
        destination: String,
        matchedFolder: String?,
    ): String {
        if (matchedFolder != null) {
            val prefix = matchedFolder.substringAfterLast('/')
            val suffix = currentPath.removePrefix("$matchedFolder/")
            if (suffix.isNotBlank()) {
                return "$destination/$prefix/$suffix"
            }
        }
        val name = currentPath.substringAfterLast('/').takeIf { it.isNotBlank() }
            ?: fallbackFileName(track)
        return "$destination/${LibraryPaths.sanitizeSegment(name)}"
    }

    private fun fallbackFileName(track: TrackEntity): String {
        val stem = LibraryPaths.sanitizeSegment(track.title.ifBlank { track.id })
        val extension = AudioFormat.fromWire(track.format)?.wireValue
        return if (extension != null) "$stem.$extension" else stem
    }

    private fun localSource(track: TrackEntity): File? {
        val relative = storage.fileFor(track.relativePath)
        if (relative.isFile && isInsideMusicDir(relative)) {
            return relative
        }
        val absolutePath = track.filePath.takeIf { path -> path.isNotBlank() } ?: return null
        val absolute = File(absolutePath)
        return absolute.takeIf { file -> file.isFile && isInsideMusicDir(file) }
    }

    private fun uniqueRelativePath(candidate: String, usedPaths: Set<String>): String {
        if (candidate !in usedPaths && !storage.fileFor(candidate).exists()) {
            return candidate
        }
        val slash = candidate.lastIndexOf('/')
        val directory = if (slash >= 0) candidate.substring(0, slash + 1) else ""
        val name = candidate.substring(slash + 1)
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var counter = 2
        while (true) {
            val next = "$directory$stem ($counter)$extension"
            if (next !in usedPaths && !storage.fileFor(next).exists()) {
                return next
            }
            counter++
        }
    }

    private fun isInsideMusicDir(file: File): Boolean {
        val root = runCatching { storage.musicDir.canonicalFile }.getOrNull() ?: return false
        val target = runCatching { file.canonicalFile }.getOrNull() ?: return false
        return target.path.startsWith(root.path + File.separator)
    }

    private fun pruneEmptyParents(start: File?) {
        val root = storage.musicDir.absoluteFile
        var directory = start?.absoluteFile
        while (directory != null && directory.path.startsWith(root.path + File.separator)) {
            val children = directory.listFiles() ?: break
            if (children.isNotEmpty() || !directory.delete()) {
                break
            }
            directory = directory.parentFile
        }
    }
}
