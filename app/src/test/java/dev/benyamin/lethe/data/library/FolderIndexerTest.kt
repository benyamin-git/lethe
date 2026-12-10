package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakeTrackDao
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderIndexerTest {

    @Test
    fun rebuildCreatesEveryAncestorWithSubtreeCounts() = runBlocking {
        val trackDao = FakeTrackDao().apply {
            relativePaths = listOf(
                "Root/A/one.flac",
                "Root/A/two.flac",
                "Root/top.flac",
                "Root/B/C/three.flac",
            )
        }
        val folderDao = FakeFolderDao()

        FolderIndexer(trackDao, folderDao).rebuild()

        val byPath = folderDao.folders.associateBy { folder -> folder.path }
        assertEquals(
            setOf("Root", "Root/A", "Root/B", "Root/B/C"),
            byPath.keys,
        )
        assertEquals(4, byPath.getValue("Root").trackCount)
        assertEquals(2, byPath.getValue("Root/A").trackCount)
        assertEquals(1, byPath.getValue("Root/B").trackCount)
        assertEquals(1, byPath.getValue("Root/B/C").trackCount)
        assertEquals("Root", byPath.getValue("Root/A").importRoot)
        assertEquals("A", byPath.getValue("Root/A").relativePath)
        assertEquals("A", byPath.getValue("Root/A").displayName)
    }

    @Test
    fun rebuildReplacesThePreviousTree() = runBlocking {
        val trackDao = FakeTrackDao().apply {
            relativePaths = listOf("Root/Only/one.flac")
        }
        val folderDao = FakeFolderDao()

        FolderIndexer(trackDao, folderDao).rebuild()
        trackDao.relativePaths = listOf("Other/two.flac")
        FolderIndexer(trackDao, folderDao).rebuild()

        assertEquals(
            setOf("Other"),
            folderDao.folders.map { folder -> folder.path }.toSet(),
        )
    }
}
