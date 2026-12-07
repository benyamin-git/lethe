package dev.benyamin.lethe.data.stats

import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.util.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Aggregates the local play history for the dashboard and Home. Stats are
 * always available offline and never leave the device unless the user exports
 * them. Live metadata wins for tracks that still exist; deleted tracks keep
 * their snapshot labels.
 */
@Singleton
class StatsRepository @Inject constructor(
    private val playEventDao: PlayEventDao,
    private val trackDao: TrackDao,
    private val clock: Clock,
) {

    // shortcut: the selected range is aggregated in memory after one ordered scan; move to SQL GROUP BY if histories exceed ~100k events.
    fun bundle(range: StatsRange): Flow<StatsBundle> = combine(
        playEventDao.observeAll(),
        trackDao.observeAll(),
    ) { events, tracks ->
        val trackMap = tracks.associateBy { track -> track.id }
        val today = today()
        val firstDay = firstDayOfWeek()
        StatsBundle(
            range = range,
            summary = StatsSql.summarize(range, events, trackMap, today, firstDay),
            topArtists = StatsSql.topArtists(range, events, trackMap, TOP_LIMIT),
            topAlbums = StatsSql.topAlbums(range, events, trackMap, TOP_LIMIT),
            topTracks = StatsSql.topTracks(range, events, trackMap, TOP_LIMIT),
            topGenres = StatsSql.topGenres(range, events, trackMap, TOP_LIMIT),
            heatmap = StatsSql.heatmap(range, events, today, firstDay),
        )
    }.flowOn(Dispatchers.Default)

    fun summary(range: StatsRange): Flow<StatsSummary> =
        bundle(range).map { bundle -> bundle.summary }

    fun topArtists(range: StatsRange, limit: Int): Flow<List<TopArtist>> =
        bundle(range).map { bundle -> bundle.topArtists.take(limit) }

    fun topAlbums(range: StatsRange, limit: Int): Flow<List<TopAlbum>> =
        bundle(range).map { bundle -> bundle.topAlbums.take(limit) }

    fun topTracks(range: StatsRange, limit: Int): Flow<List<TopTrack>> =
        bundle(range).map { bundle -> bundle.topTracks.take(limit) }

    fun topGenres(range: StatsRange, limit: Int): Flow<List<TopGenre>> =
        bundle(range).map { bundle -> bundle.topGenres.take(limit) }

    fun heatmap(range: StatsRange): Flow<List<HeatmapCell>> =
        bundle(range).map { bundle -> bundle.heatmap }

    fun availableYears(): Flow<List<Int>> = playEventDao.observeAll()
        .map { events -> StatsSql.availableYears(events, today()) }
        .flowOn(Dispatchers.Default)

    fun recentlyPlayedAlbums(limit: Int): Flow<List<AlbumSummary>> = combine(
        playEventDao.observeAll(),
        trackDao.observeAll(),
    ) { events, tracks ->
        StatsSql.recentlyPlayedAlbums(
            events = events,
            tracks = tracks.associateBy { track -> track.id },
            limit = limit,
        )
    }.flowOn(Dispatchers.Default)

    /** Listening in the locale's current week, used by the Home card. */
    fun currentWeek(): Flow<StatsSummary> = combine(
        playEventDao.observeAll(),
        trackDao.observeAll(),
    ) { events, tracks ->
        StatsSql.weekSummary(
            events = events,
            tracks = tracks.associateBy { track -> track.id },
            today = today(),
            firstDayOfWeek = firstDayOfWeek(),
        )
    }.flowOn(Dispatchers.Default)

    private fun today(): LocalDate =
        Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun firstDayOfWeek(): DayOfWeek =
        WeekFields.of(Locale.getDefault()).firstDayOfWeek

    private companion object {
        const val TOP_LIMIT = 50
    }
}

internal fun fallbackContinueAlbums(
    recentTracks: List<Track>,
    albums: List<AlbumSummary>,
    limit: Int,
): List<AlbumSummary> = StatsSql.fallbackContinueAlbums(recentTracks, albums, limit)
