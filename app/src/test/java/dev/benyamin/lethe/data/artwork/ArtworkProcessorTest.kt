package dev.benyamin.lethe.data.artwork

import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.data.tags.MAX_ARTWORK_BYTES
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArtworkProcessorTest {

    private val processor = ArtworkProcessor()

    @Test
    fun jpegAndPngBytesAreAcceptedAndHashedStably() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3)
        val png = PNG_SIGNATURE + byteArrayOf(4, 5, 6)

        assertEquals(sha256(jpeg), processor.process(jpeg).getOrThrow())
        assertEquals(sha256(png), processor.process(png).getOrThrow())
        assertEquals(processor.process(jpeg), processor.process(jpeg.copyOf()))
    }

    @Test
    fun emptyOversizedAndUnknownBytesAreRejected() {
        assertTrue(processor.process(ByteArray(0)).isFailure)
        assertTrue(processor.process(ByteArray(MAX_ARTWORK_BYTES + 1) { 1 }).isFailure)

        val pngTooLarge = PNG_SIGNATURE + ByteArray(MAX_ARTWORK_BYTES)
        assertTrue(processor.process(pngTooLarge).isFailure)

        val gif = "GIF89a".toByteArray()
        assertTrue(processor.process(gif).isFailure)
    }

    @Test
    fun albumArtworkPrefersTheMostCommonHashThenTheFirst() {
        val tracks = listOf(
            trackEntity(id = "a", artworkHash = "first").toTrack(),
            trackEntity(id = "b", artworkHash = null).toTrack(),
            trackEntity(id = "c", artworkHash = "common").toTrack(),
            trackEntity(id = "d", artworkHash = "common").toTrack(),
            trackEntity(id = "e", artworkHash = "first").toTrack(),
            trackEntity(id = "f", artworkHash = "common").toTrack(),
        )

        assertEquals("common", albumArtwork(tracks))
        assertEquals(
            "first",
            albumArtwork(
                listOf(
                    trackEntity(id = "a", artworkHash = "first").toTrack(),
                    trackEntity(id = "c", artworkHash = "common").toTrack(),
                ),
            ),
        )
        assertNull(albumArtwork(tracks.map { it.copy(artworkHash = null) }))
        assertNull(albumArtwork(emptyList()))
    }
}

class ArtworkRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: ArtworkTestStorage
    private lateinit var repository: ArtworkRepository

    @Test
    fun importWritesAndReusesTheContentAddressedFile() = runBlocking {
        storage = ArtworkTestStorage(temporaryFolder.newFolder("library"))
        repository = ArtworkRepository(storage, ArtworkProcessor())
        val bytes = PNG_SIGNATURE + byteArrayOf(7, 8, 9)

        val hash = repository.import(bytes)

        assertEquals(sha256(bytes), hash)
        val file = repository.file(hash)
        assertTrue(file.isFile)
        assertArrayEquals(bytes, file.readBytes())

        file.setLastModified(1_000L)
        val again = repository.import(bytes.copyOf())
        assertEquals(hash, again)
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(1_000L, file.lastModified())
    }

    @Test
    fun readReturnsStoredBytesAndNullForMissingHashes() = runBlocking {
        storage = ArtworkTestStorage(temporaryFolder.newFolder("library"))
        repository = ArtworkRepository(storage, ArtworkProcessor())
        val bytes = PNG_SIGNATURE + byteArrayOf(1)

        val hash = repository.import(bytes)

        assertArrayEquals(bytes, repository.read(hash))
        assertNull(repository.read("missing"))
        assertFalse(storage.artworkFile("missing").exists())
    }

    @Test
    fun importRejectsInvalidBytes() = runBlocking {
        storage = ArtworkTestStorage(temporaryFolder.newFolder("library"))
        repository = ArtworkRepository(storage, ArtworkProcessor())

        val error = runCatching { repository.import("not an image".toByteArray()) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }
}

class ArtworkTestStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}

private val PNG_SIGNATURE = byteArrayOf(
    0x89.toByte(),
    0x50,
    0x4E,
    0x47,
    0x0D,
    0x0A,
    0x1A,
    0x0A,
)
