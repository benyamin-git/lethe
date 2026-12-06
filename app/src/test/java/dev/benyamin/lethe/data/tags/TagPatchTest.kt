package dev.benyamin.lethe.data.tags

import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.artwork.ArtworkProcessor
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TagPatchTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: TestTagStorage
    private lateinit var trackDao: FakeTrackDao
    private lateinit var repository: TagRepository

    @Before
    fun setUp() {
        storage = TestTagStorage(temporaryFolder.newFolder("tags"))
        trackDao = FakeTrackDao()
        repository = TagRepository(
            trackDao = trackDao,
            artworkRepository = ArtworkRepository(storage, ArtworkProcessor()),
            clock = Clock { 1_000L },
        )
        trackDao.storedById[TRACK_ID] = entity()
    }

    @Test
    fun patchOnlyTouchesChangedFields() = runBlocking {
        val updated = repository.applyPatch(
            TRACK_ID,
            TagPatch(
                title = FieldChange.Set("  New Title  "),
                year = FieldChange.Clear,
                trackNo = FieldChange.Set(5),
                genre = FieldChange.Clear,
                comment = FieldChange.Set("   "),
            ),
        )

        assertEquals("New Title", updated.title)
        assertEquals("Aria Dial", updated.artist)
        assertEquals("Glass Harbor", updated.album)
        assertEquals("Aria Dial", updated.albumArtist)
        assertNull(updated.year)
        assertEquals(5, updated.trackNo)
        assertEquals(1, updated.discNo)
        assertNull(updated.genre)
        assertEquals("Aria", updated.composer)
        assertNull(updated.comment)
        assertEquals("flac", trackDao.lastUpserted!!.format)
        assertTrue(trackDao.lastUpserted!!.dirty)
        assertEquals(1_000L, trackDao.lastUpserted!!.updatedAt)
        assertEquals(500L, trackDao.lastUpserted!!.importedAt)
        assertEquals("blob-old", trackDao.lastUpserted!!.blobHash)
    }

    @Test
    fun unchangedPatchKeepsEveryStoredField() = runBlocking {
        val updated = repository.applyPatch(TRACK_ID, TagPatch())

        assertEquals("Nightfall", updated.title)
        assertEquals("Aria Dial", updated.artist)
        assertEquals("Glass Harbor", updated.album)
        assertEquals(2026, updated.year)
        assertEquals(4, updated.trackNo)
        assertEquals(1, updated.discNo)
        assertEquals("Dream Pop", updated.genre)
        assertEquals("Aria", updated.composer)
        assertEquals("Recorded at the old harbor.", updated.comment)
        assertEquals(1_000L, trackDao.lastUpserted!!.updatedAt)
    }

    @Test
    fun settingArtworkStoresAHashNamedBlob() = runBlocking {
        val bytes = pngBytes()

        val updated = repository.applyPatch(
            TRACK_ID,
            TagPatch(artwork = FieldChange.Set(bytes)),
        )

        val hash = sha256(bytes)
        assertEquals(hash, updated.artworkHash)
        assertEquals(bytes.toList(), storage.artworkFile(hash).readBytes().toList())
    }

    @Test
    fun clearingOrNullingArtworkRemovesTheHash() = runBlocking {
        trackDao.storedById[TRACK_ID] = entity(artworkHash = "art-old")

        val cleared = repository.applyPatch(
            TRACK_ID,
            TagPatch(artwork = FieldChange.Clear),
        )
        assertNull(cleared.artworkHash)

        val nulled = repository.applyPatch(
            TRACK_ID,
            TagPatch(artwork = FieldChange.Set(null)),
        )
        assertNull(nulled.artworkHash)
    }

    @Test
    fun invalidArtworkIsRejectedBeforeTheDatabaseChanges() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                repository.applyPatch(
                    TRACK_ID,
                    TagPatch(artwork = FieldChange.Set("not an image".toByteArray())),
                )
            }
        }
        assertNull(trackDao.lastUpserted)
        assertTrue(storage.artworkDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun unknownTrackFails() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.applyPatch("missing", TagPatch()) }
        }
    }

    @Test
    fun validatorAcceptsJpegAndPngOnly() {
        assertTrue(validateArtwork(pngBytes()).isSuccess)
        assertTrue(validateArtwork(jpegBytes()).isSuccess)
        assertTrue(validateArtwork(ByteArray(0)).isFailure)
        assertTrue(validateArtwork("plain text".toByteArray()).isFailure)
        assertTrue(validateArtwork(ByteArray(16) { 0x42 }).isFailure)
    }

    @Test
    fun validatorRejectsArtworkOverTenMegabytes() {
        val oversized = pngBytes() + ByteArray(MAX_ARTWORK_BYTES)

        assertTrue(oversized.size > MAX_ARTWORK_BYTES)
        assertTrue(validateArtwork(oversized).isFailure)
    }

    @Test
    fun diffsPreserveEqualValuesAndClearBlanks() {
        assertEquals(FieldChange.Unchanged, requiredTextChange(" Nightfall ", "Nightfall"))
        assertEquals(FieldChange.Set("New"), requiredTextChange(" New ", "Nightfall"))
        assertEquals(FieldChange.Unchanged, optionalTextChange("Dream Pop", "Dream Pop"))
        assertEquals(FieldChange.Clear, optionalTextChange("   ", "Dream Pop"))
        assertEquals(FieldChange.Unchanged, optionalTextChange("", null))
        assertEquals(FieldChange.Unchanged, numberChange(2026, 2026))
        assertEquals(FieldChange.Clear, numberChange(null, 2026))
        assertEquals(FieldChange.Set(3), numberChange(3, null))
    }

    private fun entity(artworkHash: String? = null) = TrackEntity(
        id = TRACK_ID,
        title = "Nightfall",
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 4,
        discNo = 1,
        genre = "Dream Pop",
        composer = "Aria",
        comment = "Recorded at the old harbor.",
        durationMs = 222_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/Nightfall.flac",
        filePath = "/music/Root/Nightfall.flac",
        fileSize = 1_000L,
        blobHash = "blob-old",
        artworkHash = artworkHash,
        importedAt = 500L,
        addedAt = 600L,
        updatedAt = 700L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = false,
        deletedAt = null,
    )

    private fun pngBytes(): ByteArray = byteArrayOf(
        0x89.toByte(),
        0x50,
        0x4E,
        0x47,
        0x0D,
        0x0A,
        0x1A,
        0x0A,
        0x11,
        0x22,
        0x33,
    )

    private fun jpegBytes(): ByteArray = byteArrayOf(
        0xFF.toByte(),
        0xD8.toByte(),
        0xFF.toByte(),
        0xE0.toByte(),
        0x00,
        0x10,
    )

    private companion object {
        const val TRACK_ID = "tag-track"
    }
}

private class TestTagStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}
