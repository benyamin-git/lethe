package dev.benyamin.lethe.data.tags

import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.artwork.ArtworkProcessor
import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.util.Clock
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BulkPatchTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var trackDao: FakeTrackDao
    private lateinit var repository: TagRepository

    @Before
    fun setUp() {
        trackDao = FakeTrackDao()
        repository = TagRepository(
            trackDao = trackDao,
            artworkRepository = ArtworkRepository(
                BulkTestStorage(temporaryFolder.newFolder("bulk")),
                ArtworkProcessor(),
            ),
            clock = Clock { 1_000L },
        )
        trackDao.storedById[FIRST_ID] = entity(FIRST_ID, "First Light")
        trackDao.storedById[SECOND_ID] = entity(SECOND_ID, "Second Wind")
    }

    @Test
    fun bulkPatchOnlyCarriesSwitchedOnFields() {
        val patch = buildBulkPatch(
            mapOf(
                BulkField.Album to "  Glass Harbor ",
                BulkField.Year to "2026",
                BulkField.Genre to "  ",
            ),
        ).getOrThrow()

        assertEquals(FieldChange.Set("Glass Harbor"), patch.album)
        assertEquals(FieldChange.Set(2026), patch.year)
        assertEquals(FieldChange.Clear, patch.genre)
        assertEquals(FieldChange.Unchanged, patch.title)
        assertEquals(FieldChange.Unchanged, patch.artist)
        assertEquals(FieldChange.Unchanged, patch.artwork)
    }

    @Test
    fun blankRequiredFieldBecomesAnExplicitClear() {
        val patch = buildBulkPatch(mapOf(BulkField.Title to "   ")).getOrThrow()

        assertEquals(FieldChange.Clear, patch.title)
    }

    @Test
    fun invalidYearIsRejected() {
        assertTrue(buildBulkPatch(mapOf(BulkField.Year to "0")).isFailure)
        assertTrue(buildBulkPatch(mapOf(BulkField.Year to "nope")).isFailure)
        assertTrue(buildBulkPatch(emptyMap()).isFailure)
    }

    @Test
    fun bulkApplyUpdatesEverySelectedTrackAndKeepsOtherFields() = runBlocking {
        val patch = buildBulkPatch(
            mapOf(
                BulkField.Album to "New Album",
                BulkField.AlbumArtist to "New Artist",
            ),
        ).getOrThrow()

        val changed = repository.applyBulk(listOf(FIRST_ID, SECOND_ID), patch)

        assertEquals(2, changed)
        listOf(FIRST_ID, SECOND_ID).forEach { id ->
            val track = checkNotNull(trackDao.storedById[id])
            assertEquals("New Album", track.album)
            assertEquals("New Artist", track.albumArtist)
            assertEquals("Dream Pop", track.genre)
            assertEquals(2026, track.year)
            assertTrue(track.dirty)
            assertEquals(1_000L, track.updatedAt)
        }
        assertEquals("First Light", trackDao.storedById.getValue(FIRST_ID).title)
        assertEquals("Second Wind", trackDao.storedById.getValue(SECOND_ID).title)
    }

    @Test
    fun sharedBulkValuesOnlyIncludeFieldsMatchingAcrossTheWholeSelection() = runBlocking {
        val shared = repository.sharedBulkValues(listOf(FIRST_ID, SECOND_ID))

        assertEquals("Aria Dial", shared[BulkField.Artist])
        assertEquals("Old Album", shared[BulkField.Album])
        assertEquals("Aria Dial", shared[BulkField.AlbumArtist])
        assertEquals("Dream Pop", shared[BulkField.Genre])
        assertEquals("2026", shared[BulkField.Year])
        assertNull(shared[BulkField.Title])

        val single = repository.sharedBulkValues(listOf(FIRST_ID))
        assertEquals("First Light", single[BulkField.Title])
        assertTrue(repository.sharedBulkValues(emptyList()).isEmpty())
    }

    @Test
    fun sharedBulkValuesTreatMissingAndPresentValuesAsDifferent() = runBlocking {
        trackDao.storedById[SECOND_ID] = entity(SECOND_ID, "Second Wind").copy(genre = null)

        val shared = repository.sharedBulkValues(listOf(FIRST_ID, SECOND_ID))

        assertNull(shared[BulkField.Genre])
        assertEquals("Old Album", shared[BulkField.Album])
    }

    @Test
    fun bulkApplyIgnoresIdsThatNoLongerExist() = runBlocking {
        val changed = repository.applyBulk(
            listOf(FIRST_ID, "missing"),
            TagPatch(album = FieldChange.Set("Still Here")),
        )

        assertEquals(1, changed)
        assertEquals("Still Here", trackDao.storedById.getValue(FIRST_ID).album)
    }

    private fun entity(id: String, title: String) = TrackEntity(
        id = id,
        title = title,
        artist = "Aria Dial",
        album = "Old Album",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Dream Pop",
        composer = "Aria",
        comment = null,
        durationMs = 180_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/$id.flac",
        filePath = "/music/Root/$id.flac",
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        importedAt = 500L,
        addedAt = 600L,
        updatedAt = 700L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = false,
        deletedAt = null,
    )

    private companion object {
        const val FIRST_ID = "bulk-first"
        const val SECOND_ID = "bulk-second"
    }
}

private class BulkTestStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}
