package dev.benyamin.lethe.db

import androidx.room3.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.TrackEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DetailQueryTest {

    private lateinit var database: LetheDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun albumTracksSortByDiscThenTrackAndMatchTheFallbackKey() = runBlocking {
        database.trackDao().upsertAll(
            listOf(
                track(id = "b2", title = "Second", disc = 2, track = 1),
                track(id = "a2", title = "Finale", disc = 1, track = 2),
                track(id = "a1", title = "Overture", disc = 1, track = 1),
                track(id = "other", title = "Elsewhere", album = "Other"),
                track(
                    id = "fallback",
                    title = "Solo",
                    album = "Solo Album",
                    albumArtist = "",
                ),
            ),
        )

        val album = database.trackDao().observeAlbumTracks("Album Artist|Glass Harbor").first()
        val fallback = database.trackDao().observeAlbumTracks("Aria Dial|Solo Album").first()

        assertEquals(listOf("a1", "a2", "b2"), album.map { record -> record.track.id })
        assertEquals(listOf("fallback"), fallback.map { record -> record.track.id })
    }

    @Test
    fun artistAndGenreQueriesReturnOnlyTheirTracks() = runBlocking {
        database.trackDao().upsertAll(
            listOf(
                track(id = "one", title = "One"),
                track(id = "two", title = "Two", artist = "Other Artist"),
                track(id = "three", title = "Three", genre = "Jazz"),
            ),
        )

        val artist = database.trackDao().observeArtistTracks("Aria Dial").first()
        val genre = database.trackDao().observeGenreTracks("Rock").first()

        assertEquals(listOf("one", "three"), artist.map { record -> record.track.id })
        assertEquals(listOf("one", "two"), genre.map { record -> record.track.id })
    }

    @Test
    fun folderQueryReturnsDirectChildrenOnly() = runBlocking {
        database.trackDao().upsertAll(
            listOf(
                track(id = "direct", title = "Direct", relativePath = "Root/Sub/direct.flac"),
                track(id = "nested", title = "Nested", relativePath = "Root/Sub/Deep/nested.flac"),
                track(id = "root", title = "Root", relativePath = "Root/root.flac"),
            ),
        )

        val direct = database.trackDao().observeFolderTracks("Root/Sub").first()

        assertEquals(listOf("direct"), direct.map { record -> record.track.id })
    }

    private fun track(
        id: String,
        title: String,
        artist: String = "Aria Dial",
        album: String = "Glass Harbor",
        albumArtist: String = "Album Artist",
        disc: Int? = 1,
        track: Int? = 1,
        genre: String? = "Rock",
        relativePath: String = "Root/$id.flac",
    ): TrackEntity = TrackEntity(
        id = id,
        title = title,
        artist = artist,
        album = album,
        // Empty album artist exercises the COALESCE fallback to the track artist.
        albumArtist = albumArtist,
        year = 2026,
        trackNo = track,
        discNo = disc,
        genre = genre,
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 320_000,
        relativePath = relativePath,
        filePath = "/music/$id.flac",
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        importedAt = 1_000L,
        addedAt = 1_000L,
        updatedAt = 1_000L,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )
}
