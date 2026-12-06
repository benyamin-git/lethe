package dev.benyamin.lethe.data.search

import dev.benyamin.lethe.data.FakePlaylistDao
import dev.benyamin.lethe.data.FakeTrackFtsDao
import dev.benyamin.lethe.data.db.dao.AlbumSummaryRow
import dev.benyamin.lethe.data.db.dao.ArtistSummaryRow
import dev.benyamin.lethe.data.db.dao.GenreSummaryRow
import dev.benyamin.lethe.data.playlistSummaryRow
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.data.trackRecord
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRepositoryTest {

    @Test
    fun blankQueryReturnsEmptyResultsWithoutTouchingDaos() = runBlocking {
        val trackDao = FakeTrackFtsDao()
        val playlistDao = FakePlaylistDao()
        val repository = SearchRepository(trackDao, playlistDao)

        val results = repository.search("   ").first()

        assertTrue(results.isEmpty)
        assertNull(trackDao.lastMatchQuery)
        assertNull(playlistDao.lastPattern)
    }

    @Test
    fun queryBuildsPrefixMatchAndMapsGroups() = runBlocking {
        val trackDao = FakeTrackFtsDao(
            songs = listOf(trackRecord(trackEntity(id = "song"))),
            albums = listOf(
                AlbumSummaryRow("Artist|Album", "Album", "Artist", 2026, null, 2, 360_000L),
            ),
            artists = listOf(ArtistSummaryRow("Artist", null, 1, 2)),
            genres = listOf(GenreSummaryRow("Rock", 2)),
        )
        val playlistDao = FakePlaylistDao(searchResults = listOf(playlistSummaryRow()))
        val repository = SearchRepository(trackDao, playlistDao)

        val results = repository.searchOnce("Hun")

        assertEquals("Hun*", trackDao.lastMatchQuery)
        assertEquals("album:Hun* OR albumArtist:Hun*", trackDao.lastAlbumMatch)
        assertEquals("artist:Hun*", trackDao.lastArtistMatch)
        assertEquals("genre:Hun*", trackDao.lastGenreMatch)
        assertEquals("Hun%", trackDao.lastStartsWith)
        assertEquals("%Hun%", trackDao.lastContains)
        assertEquals(SearchRepository.RESULT_LIMIT, trackDao.lastLimit)
        assertEquals("%Hun%", playlistDao.lastPattern)
        assertEquals(SearchRepository.RESULT_LIMIT, playlistDao.lastLimit)
        assertEquals(listOf("song"), results.songs.map { it.id })
        assertEquals(listOf("Artist|Album"), results.albums.map { it.key })
        assertEquals(listOf("Artist"), results.artists.map { it.name })
        assertEquals(listOf("Rock"), results.genres.map { it.name })
        assertEquals(listOf("Mix"), results.playlists.map { it.name })
    }

    @Test
    fun multiTermAlbumQueryOrsAlbumAndArtistPerTerm() = runBlocking {
        val trackDao = FakeTrackFtsDao()
        val repository = SearchRepository(trackDao, FakePlaylistDao())

        repository.searchOnce("AC/DC")

        assertEquals(
            "album:AC* OR albumArtist:AC* OR album:DC* OR albumArtist:DC*",
            trackDao.lastAlbumMatch,
        )
    }

    @Test
    fun ftsQueryKeepsOnlyLettersAndDigitsAsPrefixTerms() {
        assertEquals("AC* DC*", ftsQueryFor("AC/DC"))
        assertEquals("hun* OR*", ftsQueryFor("\"hun\" OR"))
        assertEquals("Don* t* Stop*", ftsQueryFor("Don't Stop"))
        assertEquals("rock* ball*", ftsQueryFor("rock rock ball"))
        assertNull(ftsQueryFor("   \"()*:^ "))
    }

    @Test
    fun likeWildcardsAreEscaped() {
        assertEquals("50\\%\\_off\\\\", "50%_off\\".escapeLike())
    }
}
