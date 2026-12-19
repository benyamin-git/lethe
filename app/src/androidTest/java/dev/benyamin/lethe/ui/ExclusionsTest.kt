package dev.benyamin.lethe.ui

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.data.sync.BlobDownloader
import dev.benyamin.lethe.data.sync.BlobKind
import dev.benyamin.lethe.data.sync.DownloadQueue
import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.sync.MirrorGate
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.data.sync.TransferResult
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.sync.ExclusionsScreen
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.util.Clock
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExclusionsTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var database: LetheDatabase
    private lateinit var storage: ExclusionTestStorage
    private lateinit var repository: ExclusionRepository
    private lateinit var mirror: MirrorManager

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        storage = ExclusionTestStorage(
            File(context.cacheDir, "exclusions-test").apply { deleteRecursively() },
        )
        repository = ExclusionRepository(
            trackDao = database.trackDao(),
            exclusionDao = database.exclusionDao(),
            storage = storage,
            mirror = MirrorTrigger {},
            clock = Clock { 1L },
        )
        mirror = MirrorManager(
            trackDao = database.trackDao(),
            exclusionDao = database.exclusionDao(),
            storage = storage,
            preflight = StoragePreflight(FreeSpace { 10L * 1024 * 1024 * 1024 }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, destination, _ ->
                    destination.parentFile?.mkdirs()
                    destination.writeBytes(byteArrayOf(1, 2, 3))
                    TransferResult.Success(hash, 3)
                },
            ),
            gate = MirrorGate { true },
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun removeDeletesTheFileAndTheMirrorSkipsIt() = runBlocking {
        val file = seedTrack("track-1")

        repository.excludeTrack("track-1")

        assertFalse(file.exists())
        assertEquals(
            listOf("track-1"),
            database.exclusionDao().getAll().map { it.trackId },
        )
        assertTrue(database.trackDao().getDirty().isEmpty())
        assertTrue(mirror.plan().missing.isEmpty())
    }

    @Test
    fun restoreDownloadsTheFileAgain() = runBlocking {
        val file = seedTrack("track-1")
        repository.excludeTrack("track-1")

        repository.restoreTrack("track-1")

        val plan = mirror.plan()
        assertEquals(
            listOf("track-1"),
            plan.missing.filter { ref -> ref.kind == BlobKind.Audio }
                .mapNotNull { ref -> ref.trackId },
        )
        val result = mirror.download(plan)

        assertEquals(1, result.downloaded)
        assertTrue(file.isFile)
        assertEquals(file.absolutePath, database.trackDao().getById("track-1")?.filePath)
    }

    @Test
    fun storageSizeMatchesFilesOnDisk() = runBlocking {
        val first = seedTrack("track-1")
        seedTrack("track-2")
        assertEquals(6L, database.trackDao().observeLibrarySize().first())

        repository.excludeTrack("track-1")
        assertFalse(first.exists())
        assertEquals(3L, database.trackDao().observeLibrarySize().first())

        repository.restoreTrack("track-1")
        mirror.download(mirror.plan())
        assertEquals(6L, database.trackDao().observeLibrarySize().first())
    }

    @Test
    fun restoreAllEmptiesTheList() {
        runBlocking {
        seedTrack("track-1")
        seedTrack("track-2")
        repository.excludeTrack("track-1")
        repository.excludeTrack("track-2")

        compose.setContent {
            val exclusions by repository.observeAll().collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()
            LetheTheme {
                ExclusionsScreen(
                    exclusions = exclusions,
                    onRestore = {},
                    onRestoreAll = { scope.launch { repository.restoreAll() } },
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag("exclusion-track-1").assertIsDisplayed()
        compose.onNodeWithTag("exclusion-track-2").assertIsDisplayed()
        compose.onNodeWithTag("exclusions-restore-all").performClick()

        compose.waitUntil(5_000) {
            runBlocking { database.exclusionDao().getAll().isEmpty() }
        }
        compose.onNodeWithText("No excluded tracks").assertIsDisplayed()
        }
    }

    @Test
    fun excludedRowShowsTheServerBadgeAndDownloadAction() = runBlocking {
        seedTrack("track-1")
        repository.excludeTrack("track-1")
        val track = database.trackDao().getById("track-1")!!.toTrack(
            TrackAvailability.Excluded,
        )
        var downloaded = false

        compose.setContent {
            LetheTheme {
                SongRow(
                    track = track,
                    onClick = {},
                    onDownload = { downloaded = true },
                )
            }
        }

        compose.onNodeWithText("On server").assertIsDisplayed()
        compose.onNodeWithTag("song-more-track-1").performClick()
        compose.onNodeWithTag("song-download-track-1").performClick()

        assertTrue(downloaded)
    }

    private suspend fun seedTrack(id: String): File {
        val file = storage.fileFor("Root/$id.flac").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        database.trackDao().upsert(
            TrackEntity(
                id = id,
                title = "Song $id",
                artist = "Artist",
                album = "Album",
                albumArtist = "Artist",
                year = null,
                trackNo = 1,
                discNo = 1,
                genre = null,
                composer = null,
                comment = null,
                durationMs = 1_000L,
                format = "flac",
                sampleRate = 44_100,
                channels = 2,
                bitRate = 1_000_000,
                relativePath = "Root/$id.flac",
                filePath = file.absolutePath,
                fileSize = 3L,
                blobHash = "hash-$id",
                artworkHash = null,
                importedAt = 1L,
                addedAt = 1L,
                updatedAt = 1L,
                lastPlayedAt = null,
                baseRevision = 7L,
                dirty = false,
                deletedAt = null,
            ),
        )
        return file
    }
}

private class ExclusionTestStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}
