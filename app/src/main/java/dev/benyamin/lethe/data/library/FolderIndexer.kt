package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.dao.FolderDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.FolderEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rebuilds the folder tree from track paths. Every directory that contains a
 * track, plus each ancestor needed to reach it, gets one row with its direct
 * track count.
 */
@Singleton
class FolderIndexer @Inject constructor(
    private val trackDao: TrackDao,
    private val folderDao: FolderDao,
) {

    suspend fun rebuild() {
        val directCounts = mutableMapOf<String, Int>()
        trackDao.getRelativePaths().forEach { relativePath ->
            val separator = relativePath.lastIndexOf('/')
            if (separator <= 0) {
                return@forEach
            }
            val directory = relativePath.substring(0, separator)
            directCounts[directory] = (directCounts[directory] ?: 0) + 1
        }

        val directories = sortedSetOf<String>()
        directCounts.keys.forEach { directory ->
            var current = directory
            while (current.isNotEmpty()) {
                directories += current
                val parentSeparator = current.lastIndexOf('/')
                current = if (parentSeparator > 0) {
                    current.substring(0, parentSeparator)
                } else {
                    ""
                }
            }
        }

        folderDao.replaceAll(
            directories.map { path ->
                FolderEntity(
                    path = path,
                    importRoot = path.substringBefore('/'),
                    relativePath = path.substringAfter('/', missingDelimiterValue = ""),
                    displayName = path.substringAfterLast('/'),
                    trackCount = directCounts[path] ?: 0,
                )
            },
        )
    }
}
