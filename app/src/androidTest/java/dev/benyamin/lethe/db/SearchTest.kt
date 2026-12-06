package dev.benyamin.lethe.db

import androidx.paging.PagingSource
import androidx.room3.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.db.dao.TrackRecord
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.SongFilter
import dev.benyamin.lethe.data.library.SongSort
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.data.search.SearchRepository
import dev.benyamin.lethe.data.search.ftsQueryFor
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchTest {

    private lateinit var database: LetheDatabase
    private lateinit var searchRepository: SearchRepository

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        searchRepository = SearchRepository(database.trackFtsDao(), database.playlistDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun searchFindsPrefixesAcrossSongsAlbumsArtistsGenresAndPlaylists() = runBlocking {
        database.trackDao().upsertAll(
            listOf(
                track(
                    id = "hunter",
                    title = "Hunter",
                    artist = "AC/DC",
                    album = "Highway to Hell",
                    genre = "Hard Rock",
                ),
                track(
                    id = "thunder",
                    title = "Thunderstruck",
                    artist = "AC/DC",
                    album = "The Razors Edge",
                    genre = "Hard Rock",
                ),
                track(
                    id = "humble",
                    title = "HUMBLE.",
                    artist = "Kendrick Lamar",
                    album = "DAMN.",
                    genre = "Hip Hop",
                ),
            ),
        )
        database.playlistDao().upsert(
            PlaylistEntity(
                id = "playlist",
                name = "Hunting Mix",
                description = null,
                createdAt = 1_000L,
                updatedAt = 1_000L,
                baseRevision = null,
                dirty = true,
                deletedAt = null,
            ),
        )
        database.playlistDao().upsertItems(
            listOf(
                PlaylistItemEntity(
                    id = "item",
                    playlistId = "playlist",
                    trackId = "hunter",
                    position = 1.0,
                    addedAt = 1_000L,
                ),
            ),
        )

        val results = searchRepository.searchOnce("hun")

        assertEquals(listOf("Hunter"), results.songs.map { it.title })
        assertTrue(results.albums.isEmpty())
        assertEquals(listOf("Hunting Mix"), results.playlists.map { it.name })
        assertTrue(results.genres.isEmpty())
        assertTrue(results.artists.isEmpty())

        val albumResults = searchRepository.searchOnce("highway")
        assertEquals(listOf("Hunter"), albumResults.songs.map { it.title })
        assertEquals(listOf("Highway to Hell"), albumResults.albums.map { it.title })
        assertTrue(albumResults.artists.isEmpty())

        val artistResults = searchRepository.searchOnce("ac/dc")
        assertEquals(
            listOf("Hunter", "Thunderstruck"),
            artistResults.songs.map { it.title },
        )
        assertEquals(listOf("AC/DC"), artistResults.artists.map { it.name })
        assertEquals(
            listOf("Highway to Hell", "The Razors Edge"),
            artistResults.albums.map { it.title },
        )

        val genreResults = searchRepository.searchOnce("hard")
        assertEquals(listOf("Hard Rock"), genreResults.genres.map { it.name })
        assertTrue(genreResults.albums.isEmpty())
    }

    @Test
    fun renameAndDeleteLeaveNoSearchableStaleRows() = runBlocking {
        val original = track(id = "track", title = "Original Name")
        database.trackDao().upsert(original)

        assertEquals(
            listOf("track"),
            database.trackFtsDao()
                .searchSongs("Orig*", "Orig%", "%Orig%", 20)
                .map { it.track.id },
        )

        database.trackDao().upsert(original.copy(title = "Renamed Song"))

        assertTrue(
            database.trackFtsDao()
                .searchSongs("Orig*", "Orig%", "%Orig%", 20)
                .isEmpty(),
        )
        assertEquals(
            listOf("track"),
            database.trackFtsDao()
                .searchSongs("Rena*", "Rena%", "%Rena%", 20)
                .map { it.track.id },
        )

        database.trackDao().markDeleted("track", 2_000L)

        assertTrue(
            database.trackFtsDao()
                .searchSongs("Rena*", "Rena%", "%Rena%", 20)
                .isEmpty(),
        )

        database.trackDao().upsert(original.copy(title = "Hard Deleted"))
        database.trackDao().markDeleted("track", 3_000L)
        assertTrue(
            database.trackFtsDao()
                .searchSongs("Hard*", "Hard%", "%Hard%", 20)
                .isEmpty(),
        )
    }

    @Test
    fun pagedQueriesSortAndFilter() = runBlocking {
        database.trackDao().upsertAll(
            listOf(
                track(
                    id = "a",
                    title = "A Song",
                    artist = "Beta",
                    album = "Zulu",
                    genre = "Rock",
                    format = "flac",
                    durationMs = 100_000L,
                    addedAt = 4_000L,
                ),
                track(
                    id = "b",
                    title = "B Song",
                    artist = "Alpha",
                    album = "Yankee",
                    genre = "Jazz",
                    format = "mp3",
                    durationMs = 300_000L,
                    addedAt = 3_000L,
                ),
                track(
                    id = "c",
                    title = "C Song",
                    artist = "Gamma",
                    album = "Xray",
                    genre = "Rock",
                    format = "flac",
                    durationMs = 200_000L,
                    addedAt = 2_000L,
                    filePath = "",
                ),
                track(
                    id = "d",
                    title = "D Song",
                    artist = "Delta",
                    album = "Whiskey",
                    genre = "Rock",
                    format = "flac",
                    durationMs = 400_000L,
                    addedAt = 1_000L,
                ),
            ),
        )
        database.exclusionDao().insert(ExclusionEntity(trackId = "d", createdAt = 5_000L))

        assertEquals(
            listOf("a", "b", "c", "d"),
            load(SongSort.Title, SongFilter()).map { it.track.id },
        )
        assertEquals(
            listOf("b", "a", "d", "c"),
            load(SongSort.Artist, SongFilter()).map { it.track.id },
        )
        assertEquals(
            listOf("d", "b", "c", "a"),
            load(SongSort.Duration, SongFilter()).map { it.track.id },
        )
        assertEquals(
            listOf("a", "b", "c", "d"),
            load(SongSort.DateAdded, SongFilter()).map { it.track.id },
        )
        assertEquals(
            listOf("a", "c", "d"),
            load(SongSort.Title, SongFilter(genre = "Rock")).map { it.track.id },
        )
        assertEquals(
            listOf("a", "c", "d"),
            load(SongSort.Title, SongFilter(format = AudioFormat.Flac)).map { it.track.id },
        )
        assertEquals(
            listOf("a", "b"),
            load(SongSort.Title, SongFilter(availability = TrackAvailability.Downloaded))
                .map { it.track.id },
        )
        assertEquals(
            listOf("c"),
            load(SongSort.Title, SongFilter(availability = TrackAvailability.Missing))
                .map { it.track.id },
        )
        assertEquals(
            listOf("d"),
            load(SongSort.Title, SongFilter(availability = TrackAvailability.Excluded))
                .map { it.track.id },
        )

        val excludedRecord = load(
            SongSort.Title,
            SongFilter(availability = TrackAvailability.Excluded),
        ).single()
        assertEquals(TrackAvailability.Excluded, excludedRecord.toTrack().availability)
        val missingRecord = load(
            SongSort.Title,
            SongFilter(availability = TrackAvailability.Missing),
        ).single()
        assertEquals(TrackAvailability.Missing, missingRecord.toTrack().availability)
    }

    @Test
    fun tenThousandTracksSearchInUnderTwoHundredMilliseconds() = runBlocking {
        val tracks = (0 until 10_000).map { index ->
            track(
                id = "track-$index",
                title = if (index == 9_999) "Needle Song" else "Track $index",
                artist = "Artist ${index % 100}",
                album = "Album ${index % 500}",
                genre = if (index % 3 == 0) "Rock" else "Pop",
            )
        }
        database.trackDao().upsertAll(tracks)

        val elapsed = measureTimeMillis {
            val results = searchRepository.searchOnce("needle")
            assertEquals(listOf("Needle Song"), results.songs.map { it.title })
        }

        assertTrue("Search took $elapsed ms", elapsed < 200)
        assertEquals(
            SearchRepository.RESULT_LIMIT,
            searchRepository.searchOnce("track").songs.size,
        )
    }

    @Test
    fun playlistSearchEscapesLikeWildcards() = runBlocking {
        database.playlistDao().upsert(
            PlaylistEntity(
                id = "percent",
                name = "100% Hits",
                description = null,
                createdAt = 1_000L,
                updatedAt = 1_000L,
                baseRevision = null,
                dirty = true,
                deletedAt = null,
            ),
        )

        assertEquals("100*", ftsQueryFor("100%"))
        assertEquals(listOf("100% Hits"), searchRepository.searchOnce("100%").playlists.map { it.name })
    }

    private suspend fun load(sort: SongSort, filter: SongFilter): List<TrackRecord> {
        val source = database.trackDao().pagingSource(
            sort = sort.ordinal,
            genre = filter.genre,
            format = filter.format?.wireValue,
            availability = filter.availability?.let { availability ->
                when (availability) {
                    TrackAvailability.Downloaded -> 0
                    TrackAvailability.Missing -> 1
                    TrackAvailability.Excluded -> 2
                }
            },
        )
        val result = source.load(
            PagingSource.LoadParams.Refresh(
                key = 0,
                loadSize = 50,
                placeholdersEnabled = false,
            ),
        )
        return (result as PagingSource.LoadResult.Page).data
    }

    private fun track(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        genre: String? = "Rock",
        format: String = "flac",
        durationMs: Long = 180_000L,
        addedAt: Long = 1_000L,
        filePath: String = "/music/$id.flac",
    ): TrackEntity = TrackEntity(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = genre,
        composer = null,
        comment = null,
        durationMs = durationMs,
        format = format,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 320_000,
        relativePath = "Root/$id.flac",
        filePath = filePath,
        fileSize = 1_000L,
        blobHash = "blob-$id",
        artworkHash = null,
        importedAt = addedAt,
        addedAt = addedAt,
        updatedAt = addedAt,
        lastPlayedAt = null,
        baseRevision = null,
        dirty = true,
        deletedAt = null,
    )
}
