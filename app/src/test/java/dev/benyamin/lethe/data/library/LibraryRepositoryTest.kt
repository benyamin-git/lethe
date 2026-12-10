package dev.benyamin.lethe.data.library

import androidx.paging.testing.asSnapshot
import dev.benyamin.lethe.data.FakeFolderDao
import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.dao.AlbumSummaryRow
import dev.benyamin.lethe.data.db.dao.ArtistSummaryRow
import dev.benyamin.lethe.data.db.dao.GenreSummaryRow
import dev.benyamin.lethe.data.db.entity.FolderEntity
import dev.benyamin.lethe.data.playlistSummaryRow
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.data.trackRecord
import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryRepositoryTest {

    @Test
    fun pagedSongsPassSortAndFiltersAndMapAvailability() = runBlocking {
        val dao = FakeTrackDao(
            records = listOf(
                trackRecord(trackEntity(id = "downloaded")),
                trackRecord(trackEntity(id = "missing"), missing = true),
                trackRecord(trackEntity(id = "excluded"), excluded = true),
            ),
        )
        val repository = testRepository(dao)

        val items = repository.songs(
            sort = SongSort.Album,
            filter = SongFilter(
                genre = "Rock",
                format = AudioFormat.Flac,
                availability = TrackAvailability.Excluded,
            ),
        ).asSnapshot()

        assertEquals(
            listOf(
                TrackAvailability.Downloaded,
                TrackAvailability.Missing,
                TrackAvailability.Excluded,
            ),
            items.map { it.availability },
        )
        assertEquals(SongSort.Album.ordinal, dao.lastSort)
        assertEquals("Rock", dao.lastGenre)
        assertEquals("flac", dao.lastFormat)
        assertEquals(TrackAvailability.Excluded.queryKey, dao.lastAvailability)
    }

    @Test
    fun emptyFiltersArePassedAsNull() = runBlocking {
        val dao = FakeTrackDao()
        val repository = testRepository(dao)

        repository.songs(SongSort.Title, SongFilter()).asSnapshot()

        assertEquals(SongSort.Title.ordinal, dao.lastSort)
        assertNull(dao.lastGenre)
        assertNull(dao.lastFormat)
        assertNull(dao.lastAvailability)
    }

    @Test
    fun recentlyAddedPassesLimitAndMapsTracks() = runBlocking {
        val dao = FakeTrackDao(
            recentRecords = listOf(
                trackRecord(trackEntity(id = "new"), missing = true),
            ),
        )
        val repository = testRepository(dao)

        val recent = repository.recentlyAdded(6).first()

        assertEquals(6, dao.lastRecentLimit)
        assertEquals(listOf("new"), recent.map { it.id })
        assertEquals(TrackAvailability.Missing, recent.single().availability)
    }

    @Test
    fun summariesMapRowsAndCapPlaylistCovers() = runBlocking {
        val trackDao = FakeTrackDao().apply {
            albumSummaries = listOf(
                AlbumSummaryRow(
                    key = "Artist|Album",
                    title = "Album",
                    albumArtist = "Artist",
                    year = 2026,
                    artworkHash = "art",
                    trackCount = 3,
                    totalDurationMs = 540_000L,
                ),
            )
            artistSummaries = listOf(
                ArtistSummaryRow(
                    name = "Artist",
                    artworkHash = "art",
                    albumCount = 1,
                    trackCount = 3,
                ),
            )
            genreSummaries = listOf(GenreSummaryRow(name = "Rock", trackCount = 3))
        }
        val playlistDao = FakePlaylistDao(
            summaries = listOf(playlistSummaryRow()),
        )
        val folderDao = FakeFolderDao(
            folders = listOf(
                FolderEntity(
                    path = "Root",
                    importRoot = "Root",
                    relativePath = "",
                    displayName = "Root",
                    trackCount = 3,
                ),
                FolderEntity(
                    path = "Root/Nested",
                    importRoot = "Root",
                    relativePath = "Nested",
                    displayName = "Nested",
                    trackCount = 1,
                ),
            ),
        )
        val repository = testRepository(trackDao, playlistDao, folderDao)

        assertEquals(
            listOf("Artist|Album"),
            repository.albums().first().map { it.key },
        )
        assertEquals(listOf("Artist"), repository.artists().first().map { it.name })
        assertEquals(listOf("Rock"), repository.genres().first().map { it.name })
        val playlist = repository.playlists().first().single()
        assertEquals("Mix", playlist.name)
        assertEquals(5, playlist.trackCount)
        assertEquals(listOf("a", "b", "c", "d"), playlist.coverHashes)
        assertEquals(listOf("Root"), repository.folders().first().map { it.displayName })
    }

    @Test
    fun detailQueriesPassKeysAndMapAvailability() = runBlocking {
        val dao = FakeTrackDao().apply {
            albumTrackRecords = listOf(
                trackRecord(trackEntity(id = "album"), missing = true),
            )
            artistTrackRecords = listOf(trackRecord(trackEntity(id = "artist")))
            genreTrackRecords = listOf(trackRecord(trackEntity(id = "genre")))
            folderTrackRecords = listOf(trackRecord(trackEntity(id = "folder")))
            artistAlbumRows = listOf(
                AlbumSummaryRow(
                    key = "Artist|Album",
                    title = "Album",
                    albumArtist = "Artist",
                    year = 2026,
                    artworkHash = null,
                    trackCount = 1,
                    totalDurationMs = 180_000L,
                ),
            )
        }
        val folderDao = FakeFolderDao(
            folders = listOf(
                FolderEntity("Root", "Root", "", "Root", 1),
                FolderEntity("Root/Nested", "Root", "Nested", "Nested", 1),
            ),
        )
        val repository = testRepository(dao, folderDao = folderDao)

        val album = repository.albumTracks("Artist|Album").first()
        assertEquals(listOf("album"), album.map { it.id })
        assertEquals(TrackAvailability.Missing, album.single().availability)
        assertEquals("Artist|Album", dao.lastAlbumKey)

        assertEquals(listOf("artist"), repository.artistTracks("Artist").first().map { it.id })
        assertEquals("Artist", dao.lastArtistTracks)
        assertEquals(
            listOf("Artist|Album"),
            repository.artistAlbums("Artist").first().map { it.key },
        )
        assertEquals("Artist", dao.lastArtistAlbums)

        assertEquals(listOf("genre"), repository.genreTracks("Rock").first().map { it.id })
        assertEquals("Rock", dao.lastGenreTracks)

        assertEquals(listOf("folder"), repository.folderTracks("Root").first().map { it.id })
        assertEquals("Root", dao.lastFolderTracks)

        assertEquals("Root", repository.folder("Root").first()?.displayName)
        assertEquals(listOf("Nested"), repository.subfolders("Root").first().map { it.displayName })
        assertEquals(listOf("Root"), repository.folders().first().map { it.displayName })
    }

    @Test
    fun favouritesAreTitleSortedAndCountOnlyLiveTracks() = runBlocking {
        val dao = FakeTrackDao().apply {
            storedById["zebra"] = trackEntity(id = "zebra", title = "Zebra").copy(favourite = true)
            storedById["apple"] = trackEntity(id = "apple", title = "Apple").copy(favourite = true)
            storedById["plain"] = trackEntity(id = "plain", title = "Middle").copy(favourite = false)
            storedById["gone"] = trackEntity(id = "gone", title = "Deleted")
                .copy(favourite = true, deletedAt = 500L)
        }
        val repository = testRepository(dao)

        assertEquals(
            listOf("apple", "zebra"),
            repository.favourites().first().map { it.id },
        )
        assertEquals(2, repository.favouriteCount().first())
    }

    @Test
    fun setFavouriteMarksTheTrackDirtyAndAdvancesUpdatedAt() = runBlocking {
        val dao = FakeTrackDao().apply {
            storedById["track"] = trackEntity(id = "track", addedAt = 1_000L).copy(
                favourite = false,
                dirty = false,
                updatedAt = 1_000L,
            )
        }
        val repository = testRepository(dao, clock = Clock { 42_000L })

        repository.setFavourite("track", true)

        val updated = dao.storedById.getValue("track")
        assertTrue(updated.favourite)
        assertTrue(updated.dirty)
        assertEquals(42_000L, updated.updatedAt)
    }

    private fun testRepository(
        trackDao: FakeTrackDao,
        playlistDao: FakePlaylistDao = FakePlaylistDao(),
        folderDao: FakeFolderDao = FakeFolderDao(),
        clock: Clock = Clock { 1_000L },
    ) = LibraryRepository(
        trackDao = trackDao,
        playlistDao = playlistDao,
        folderDao = folderDao,
        storage = RepositoryTestStorage(),
        folderIndexer = FolderIndexer(trackDao, folderDao),
        clock = clock,
    )
}

private class RepositoryTestStorage : LibraryStorage {
    override val musicDir: java.io.File = java.io.File("/tmp/lethe-test-music")
    override val artworkDir: java.io.File = java.io.File("/tmp/lethe-test-artwork")
    override fun fileFor(relativePath: String): java.io.File = java.io.File(musicDir, relativePath)
    override fun artworkFile(hash: String): java.io.File = java.io.File(artworkDir, hash)
}
