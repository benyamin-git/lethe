package dev.benyamin.lethe.data.search

import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackFtsDao
import dev.benyamin.lethe.data.library.toSummary
import dev.benyamin.lethe.data.library.toTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * Searches the library through the FTS4 index. A blank query returns no results;
 * each result group is capped at [RESULT_LIMIT].
 */
@Singleton
class SearchRepository @Inject constructor(
    private val trackFtsDao: TrackFtsDao,
    private val playlistDao: PlaylistDao,
) {

    fun search(query: String): Flow<SearchResults> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return flow { emit(SearchResults.EMPTY) }
        }
        return flow { emit(searchOnce(trimmed)) }
            .flowOn(Dispatchers.IO)
    }

    internal suspend fun searchOnce(query: String): SearchResults {
        val terms = ftsTermsFor(query)
        if (terms.isEmpty()) {
            return SearchResults.EMPTY
        }
        val matchQuery = terms.joinToString(" ") { "$it*" }
        val albumMatchQuery = terms.joinToString(" OR ") { "album:$it* OR albumArtist:$it*" }
        val artistMatchQuery = terms.joinToString(" ") { "artist:$it*" }
        val genreMatchQuery = terms.joinToString(" ") { "genre:$it*" }
        val escaped = query.escapeLike()
        val startsWith = "$escaped%"
        val contains = "%$escaped%"

        return coroutineScope {
            val songs = async {
                trackFtsDao.searchSongs(matchQuery, startsWith, contains, RESULT_LIMIT)
            }
            val albums = async { trackFtsDao.searchAlbums(albumMatchQuery, RESULT_LIMIT) }
            val artists = async { trackFtsDao.searchArtists(artistMatchQuery, RESULT_LIMIT) }
            val genres = async { trackFtsDao.searchGenres(genreMatchQuery, RESULT_LIMIT) }
            val playlists = async {
                playlistDao.searchSummaries(contains, RESULT_LIMIT)
            }

            SearchResults(
                songs = songs.await().map { it.toTrack() },
                albums = albums.await().map { it.toSummary() },
                artists = artists.await().map { it.toSummary() },
                playlists = playlists.await().map { it.toSummary() },
                genres = genres.await().map { it.toSummary() },
            )
        }
    }

    companion object {
        const val RESULT_LIMIT = 20
    }
}

/**
 * Builds a safe FTS4 prefix query. Only letters and digits survive, so quotes,
 * operators and punctuation in user input cannot break the MATCH expression.
 */
internal fun ftsQueryFor(query: String): String? {
    val terms = ftsTermsFor(query)
    if (terms.isEmpty()) {
        return null
    }
    return terms.joinToString(" ") { "$it*" }
}

internal fun ftsTermsFor(query: String): List<String> = query
    .split(Regex("[^\\p{L}\\p{N}]+"))
    .filter { it.isNotEmpty() }
    .distinct()

internal fun String.escapeLike(): String = replace("\\", "\\\\")
    .replace("%", "\\%")
    .replace("_", "\\_")
