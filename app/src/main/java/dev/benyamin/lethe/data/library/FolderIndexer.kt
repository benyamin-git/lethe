package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.dao.FolderDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.FolderEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rebuilds the folder tree from track paths. Every directory that contains a
 * track, plus each ancestor needed to reach it, gets one row whose count is the
 * number of tracks in that directory and everything below it.
 */
@Singleton
class FolderIndexer @Inject constructor(
    private val trackDao: TrackDao,
    private val folderDao: FolderDao,
) {

    suspend fun rebuild() {
        val counts = mutableMapOf<String, Int>()
        trackDao.getRelativePaths().forEach { relativePath ->
            val separator = relativePath.lastIndexOf('/')
            if (separator <= 0) {
                return@forEach
            }
            var current = relativePath.substring(0, separator)
            while (current.isNotEmpty()) {
                counts[current] = (counts[current] ?: 0) + 1
                val parentSeparator = current.lastIndexOf('/')
                current = if (parentSeparator > 0) {
                    current.substring(0, parentSeparator)
                } else {
                    ""
                }
            }
        }

        folderDao.replaceAll(
            counts.keys.sorted().map { path ->
                FolderEntity(
                    path = path,
                    importRoot = path.substringBefore('/'),
                    relativePath = path.substringAfter('/', missingDelimiterValue = ""),
                    displayName = path.substringAfterLast('/'),
                    trackCount = counts.getValue(path),
                )
            },
        )
    }
}
