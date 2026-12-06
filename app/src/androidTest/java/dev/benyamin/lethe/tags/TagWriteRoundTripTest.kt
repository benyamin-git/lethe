package dev.benyamin.lethe.tags

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.tags.TagReader
import dev.benyamin.lethe.data.tags.TagWriteResult
import dev.benyamin.lethe.data.tags.TagWriter
import dev.benyamin.lethe.util.sha256
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TagWriteRoundTripTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var database: LetheDatabase

    @Inject
    lateinit var storage: LibraryStorage

    @Inject
    lateinit var tagWriter: TagWriter

    @Inject
    lateinit var tagReader: TagReader

    private val context = InstrumentationRegistry.getInstrumentation().context
    private val trashedHashes = mutableSetOf<String>()

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking { database.trackDao().deleteTracks(ALL_IDS) }
    }

    @Test
    fun writesEveryFixtureAndUpdatesTheCanonicalHash() = runBlocking {
        val cover = context.assets.open("audio/cover.png").use { input -> input.readBytes() }

        FORMATS.forEach { format ->
            val relativePath = "TagWrite/sample.$format"
            val target = storage.fileFor(relativePath).apply { parentFile?.mkdirs() }
            context.assets.open("audio/sample.$format").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            val artworkHash = "cover-$format"
            storage.artworkFile(artworkHash).writeBytes(cover)

            val originalHash = sha256(target)
            trashedHashes += originalHash
            val trackId = "tagwrite-$format"
            database.trackDao().upsert(track(trackId, relativePath, originalHash, artworkHash))

            val first = tagWriter.write(trackId) as TagWriteResult.Success
            val updated = checkNotNull(database.trackDao().getById(trackId))
            assertEquals(first.newHash, updated.blobHash)
            assertEquals(target.length(), updated.fileSize)
            assertTrue(updated.dirty)
            assertNotEquals(originalHash, updated.blobHash)
            assertEquals(sha256(target), first.newHash)
            trashedHashes += first.newHash

            val trashed = database.blobTrashDao().pending().firstOrNull { it.hash == originalHash }
            assertEquals(BlobTrashReason.TagRewrite, trashed?.reason)

            val read = checkNotNull(tagReader.read(target))
            assertEquals("Written Title", read.title)
            assertEquals("Written Artist", read.artist)
            assertEquals("Written Album", read.album)
            assertEquals("Written Album Artist", read.albumArtist)
            assertEquals("2026", read.year)
            assertEquals("3", read.track)
            assertEquals("1", read.disc)
            assertEquals("Written Genre", read.genre)
            assertEquals("Written Composer", read.composer)
            assertEquals("Written Comment", read.comment)
            assertArrayEquals(cover, read.artwork)

            database.trackDao().upsert(updated.copy(artworkHash = null))
            val second = tagWriter.write(trackId) as TagWriteResult.Success
            assertNotEquals(first.newHash, second.newHash)
            trashedHashes += second.newHash
            assertNull(tagReader.read(target)?.artwork)
            assertEquals(sha256(target), checkNotNull(database.trackDao().getById(trackId)).blobHash)
        }
    }

    @After
    fun tearDown() = runBlocking {
        database.trackDao().deleteTracks(ALL_IDS)
        trashedHashes.forEach { hash -> database.blobTrashDao().delete(hash) }
        FORMATS.forEach { format ->
            storage.fileFor("TagWrite/sample.$format").delete()
            storage.artworkFile("cover-$format").delete()
        }
    }

    private fun track(
        id: String,
        relativePath: String,
        blobHash: String,
        artworkHash: String?,
    ) = TrackEntity(
        id = id,
        title = "Written Title",
        artist = "Written Artist",
        album = "Written Album",
        albumArtist = "Written Album Artist",
        year = 2026,
        trackNo = 3,
        discNo = 1,
        genre = "Written Genre",
        composer = "Written Composer",
        comment = "Written Comment",
        durationMs = 180_000L,
        format = relativePath.substringAfterLast('.'),
        sampleRate = 44_100,
        channels = 1,
        bitRate = 128_000,
        relativePath = relativePath,
        filePath = storage.fileFor(relativePath).absolutePath,
        fileSize = 1L,
        blobHash = blobHash,
        artworkHash = artworkHash,
        importedAt = 1_000L,
        addedAt = 1_000L,
        updatedAt = 1_000L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = false,
        deletedAt = null,
    )

    private companion object {
        val FORMATS = listOf("mp3", "flac", "m4a", "ogg", "opus", "wav")
        val ALL_IDS = FORMATS.map { format -> "tagwrite-$format" }
    }
}
