package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MoveManagerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: MoveTestStorage
    private lateinit var tracks: FakeTrackDao
    private lateinit var folders: FakeFolderDao
    private lateinit var manager: MoveManager

    @Before
    fun setUp() {
        storage = MoveTestStorage(temporaryFolder.newFolder("library"))
        tracks = FakeTrackDao()
        folders = FakeFolderDao()
        manager = MoveManager(
            trackDao = tracks,
            storage = storage,
            folderIndexer = FolderIndexer(tracks, folders),
            clock = Clock { 5_000L },
        )
    }

    @Test
    fun movesFileUpdatesRowAndRebuildsFolders() = runBlocking {
        seedTrack("track-1", "Rock/song.flac")

        val result = manager.move(listOf("track-1"), "Jazz")

        assertEquals(MoveResult(moved = 1, skipped = 0, failed = 0), result)
        assertTrue(storage.fileFor("Jazz/song.flac").isFile)
        assertFalse(storage.fileFor("Rock/song.flac").exists())
        val updated = checkNotNull(tracks.getById("track-1"))
        assertEquals("Jazz/song.flac", updated.relativePath)
        assertEquals(storage.fileFor("Jazz/song.flac").absolutePath, updated.filePath)
        assertEquals(5_000L, updated.updatedAt)
        assertTrue(updated.dirty)
        assertEquals(setOf("Jazz"), folders.folders.map { folder -> folder.path }.toSet())
    }

    @Test
    fun collidingNamesGetASuffixWithoutOverwriting() = runBlocking {
        seedTrack("track-1", "Rock/song.flac")
        seedTrack("track-2", "Pop/song.flac")

        val result = manager.move(listOf("track-1", "track-2"), "Jazz")

        assertEquals(2, result.moved)
        val first = checkNotNull(tracks.getById("track-1"))
        val second = checkNotNull(tracks.getById("track-2"))
        val paths = setOf(first.relativePath, second.relativePath)
        assertEquals(setOf("Jazz/song.flac", "Jazz/song (2).flac"), paths)
        assertEquals("audio-track-1", storage.fileFor(first.relativePath).readText())
        assertEquals("audio-track-2", storage.fileFor(second.relativePath).readText())
    }

    @Test
    fun aSelectedFolderKeepsItsSubtree() = runBlocking {
        seedTrack("track-1", "Rock/Album/one.flac")
        seedTrack("track-2", "Rock/Album/Sub/two.flac")

        val result = manager.move(
            trackIds = listOf("track-1", "track-2"),
            destinationFolder = "Jazz",
            sourceFolders = listOf("Rock/Album"),
        )

        assertEquals(2, result.moved)
        assertEquals("Jazz/Album/one.flac", tracks.getById("track-1")?.relativePath)
        assertEquals(
            "Jazz/Album/Sub/two.flac",
            tracks.getById("track-2")?.relativePath,
        )
        assertTrue(storage.fileFor("Jazz/Album/Sub/two.flac").isFile)
    }

    @Test
    fun aTrackNotDownloadedYetAdoptsTheNewPath() = runBlocking {
        seedTrack("track-1", "Rock/ghost.flac", withFile = false)

        val result = manager.move(listOf("track-1"), "Jazz")

        assertEquals(1, result.moved)
        val updated = checkNotNull(tracks.getById("track-1"))
        assertEquals("Jazz/ghost.flac", updated.relativePath)
        assertEquals("", updated.filePath)
        assertTrue(updated.dirty)
        assertFalse(storage.fileFor("Jazz/ghost.flac").exists())
    }

    @Test
    fun movingIntoTheSameFolderIsSkipped() = runBlocking {
        seedTrack("track-1", "Jazz/song.flac")

        val result = manager.move(listOf("track-1"), "Jazz")

        assertEquals(MoveResult(moved = 0, skipped = 1, failed = 0), result)
        assertEquals("Jazz/song.flac", tracks.getById("track-1")?.relativePath)
    }

    @Test
    fun destinationsAreNormalizedAndParentsRejected() {
        assertEquals("Rock/Album_1", normalizeMoveDestination(" Rock / Album:1 "))
        assertEquals("Rock/Album", normalizeMoveDestination("/Rock/Album/"))
        assertNull(normalizeMoveDestination(""))
        assertNull(normalizeMoveDestination("   "))
        assertNull(normalizeMoveDestination("Rock/../Escape"))
        assertNull(normalizeMoveDestination("Rock/./Album"))
    }

    private fun seedTrack(
        id: String,
        relativePath: String,
        withFile: Boolean = true,
    ): TrackEntity {
        val file = storage.fileFor(relativePath)
        if (withFile) {
            file.parentFile?.mkdirs()
            file.writeText("audio-$id")
        }
        val track = trackEntity(
            id = id,
            title = id,
            filePath = if (withFile) file.absolutePath else "",
        ).copy(relativePath = relativePath)
        tracks.storedById[id] = track
        return track
    }
}

private class MoveTestStorage(root: File) : LibraryStorage {
    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}
