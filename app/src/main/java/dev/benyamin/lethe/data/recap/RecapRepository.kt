package dev.benyamin.lethe.data.recap

import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.stats.StatsRange
import dev.benyamin.lethe.data.stats.StatsSql
import dev.benyamin.lethe.util.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Builds the Year in Review from the local play history. A year is eligible
 * once it has one qualifying play; skipped attempts never unlock a recap.
 */
@Singleton
class RecapRepository @Inject constructor(
    private val playEventDao: PlayEventDao,
    private val trackDao: TrackDao,
    private val clock: Clock,
) {

    suspend fun load(year: Int): Recap? {
        val events = playEventDao.observeAll().first()
        val tracks = trackDao.observeAll().first().associateBy { track -> track.id }
        val hasQualifying = events.any { event ->
            !event.skipped && StatsSql.eventLocalDate(event).year == year
        }
        if (!hasQualifying) {
            return null
        }

        val range = StatsRange.year(year)
        val today = Instant.ofEpochMilli(clock.now())
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        val summary = StatsSql.summarize(range, events, tracks, today, firstDay)

        val topArtist = StatsSql.topArtists(range, events, tracks, 1)
            .firstOrNull()
            ?.let { artist ->
                RecapArtist(
                    name = artist.name,
                    plays = artist.plays,
                    listeningMs = artist.listeningMs,
                    artworkHash = artist.artworkHash,
                )
            }
        val topTrackId = StatsSql.topTrackId(range, events, tracks)
        val topSong = StatsSql.topTracks(range, events, tracks, 1)
            .firstOrNull()
            ?.let { track ->
                RecapSong(
                    trackId = topTrackId?.takeIf { id -> tracks.containsKey(id) },
                    title = track.name,
                    artist = topTrackId?.let { id -> StatsSql.trackArtist(id, events, tracks) }.orEmpty(),
                    plays = track.plays,
                    artworkHash = track.artworkHash,
                )
            }
        val topAlbumKey = StatsSql.topAlbumKey(range, events, tracks)
        val topAlbum = StatsSql.topAlbums(range, events, tracks, 1)
            .firstOrNull()
            ?.let { album ->
                RecapAlbum(
                    title = album.name,
                    artist = topAlbumKey
                        ?.let { key -> StatsSql.albumArtist(key, range, events, tracks) }
                        .orEmpty(),
                    plays = album.plays,
                    artworkHash = album.artworkHash,
                )
            }
        val longestStreak = StatsSql.longestStreakDays(year, events)

        val pages = buildList {
            add(
                RecapPage.TotalTime(
                    year = year,
                    listeningMs = summary.listeningMs,
                    plays = summary.plays,
                    artists = summary.artists,
                    albums = summary.albums,
                    longestStreakDays = longestStreak,
                    topArtist = topArtist,
                    topSong = topSong,
                    topAlbum = topAlbum,
                ),
            )
            topArtist?.let { artist -> add(RecapPage.TopArtist(year, artist)) }
            topSong?.let { song -> add(RecapPage.TopSong(year, song)) }
            topAlbum?.let { album -> add(RecapPage.TopAlbum(year, album)) }
            add(
                RecapPage.StreakAndSummary(
                    year = year,
                    longestStreakDays = longestStreak,
                    artists = summary.artists,
                    albums = summary.albums,
                    plays = summary.plays,
                ),
            )
        }
        return Recap(year = year, pages = pages)
    }
}
