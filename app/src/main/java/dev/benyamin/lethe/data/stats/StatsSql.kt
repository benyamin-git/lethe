package dev.benyamin.lethe.data.stats

import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.albumKey
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Pure statistics math. Kept out of the Room layer so every rule here can be
 * exercised with seeded events on the JVM. A play qualifies when the event was
 * not recorded as a skip; listening time and the heatmap use all recorded
 * listening, including the time spent before a skip.
 */
internal object StatsSql {

    fun eventLocalDate(event: PlayEventEntity): LocalDate =
        Instant.ofEpochMilli(event.playedAtUtc)
            .atOffset(ZoneOffset.ofTotalSeconds(event.offsetMinutes * 60))
            .toLocalDate()

    fun eventsIn(range: StatsRange, events: List<PlayEventEntity>): List<PlayEventEntity> =
        if (range.allTime) {
            events
        } else {
            events.filter { event -> eventLocalDate(event).year == range.year }
        }

    fun summarize(
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
        today: LocalDate,
        firstDayOfWeek: DayOfWeek,
    ): StatsSummary {
        val period = eventsIn(range, events)
        val qualifying = period.filterNot { event -> event.skipped }
        val listeningMs = period.sumOf { event -> event.listenedMs.coerceAtLeast(0L) }
        val comparison = comparison(range, events, today)

        return StatsSummary(
            listeningMs = listeningMs,
            plays = qualifying.size,
            artists = qualifying.map { event -> labelFor(event, tracks).artist }.distinct().size,
            albums = qualifying.map { event ->
                val label = labelFor(event, tracks)
                albumKey(label.albumArtist, label.artist, label.album)
            }.distinct().size,
            currentStreakDays = currentStreakDays(events, today),
            comparisonPercent = comparison?.percent,
            hasEnoughComparisonData = comparison != null,
        )
    }

    fun weekSummary(
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
        today: LocalDate,
        firstDayOfWeek: DayOfWeek,
    ): StatsSummary {
        val start = weekStart(today, firstDayOfWeek)
        val endExclusive = start.plusWeeks(1)
        val previousStart = start.minusWeeks(1)
        val period = events.filter { event ->
            val date = eventLocalDate(event)
            !date.isBefore(start) && date.isBefore(endExclusive)
        }
        val previous = events.filter { event ->
            val date = eventLocalDate(event)
            !date.isBefore(previousStart) && date.isBefore(start)
        }
        val qualifying = period.filterNot { event -> event.skipped }
        val previousListening = previous.sumOf { event -> event.listenedMs.coerceAtLeast(0L) }
        val previousPlays = previous.count { event -> !event.skipped }
        val listening = period.sumOf { event -> event.listenedMs.coerceAtLeast(0L) }
        val enough = previousPlays > 0 && previousListening > 0L

        return StatsSummary(
            listeningMs = listening,
            plays = qualifying.size,
            artists = qualifying.map { event -> labelFor(event, tracks).artist }.distinct().size,
            albums = qualifying.map { event ->
                val label = labelFor(event, tracks)
                albumKey(label.albumArtist, label.artist, label.album)
            }.distinct().size,
            currentStreakDays = currentStreakDays(events, today),
            comparisonPercent = if (enough) {
                (listening - previousListening) * 100.0 / previousListening
            } else {
                null
            },
            hasEnoughComparisonData = enough,
        )
    }

    fun topArtists(
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
        limit: Int,
    ): List<TopArtist> = ranked(
        groups(range, events, tracks) { _, label -> label.artist },
    ).map { (name, group) ->
        TopArtist(
            name = name,
            listeningMs = group.listeningMs,
            plays = group.plays,
            artworkHash = group.artworkHash,
        )
    }.take(limit)

    fun topAlbums(
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
        limit: Int,
    ): List<TopAlbum> = ranked(
        groups(range, events, tracks) { _, label ->
            albumKey(label.albumArtist, label.artist, label.album)
        },
    ).map { (_, group) ->
        TopAlbum(
            name = group.label.album,
            listeningMs = group.listeningMs,
            plays = group.plays,
            artworkHash = group.artworkHash,
        )
    }.take(limit)

    fun topTracks(
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
        limit: Int,
    ): List<TopTrack> = ranked(
        groups(range, events, tracks) { event, _ -> event.trackId },
    ).map { (_, group) ->
        TopTrack(
            name = group.label.title,
            listeningMs = group.listeningMs,
            plays = group.plays,
            artworkHash = group.artworkHash,
        )
    }.take(limit)

    fun topGenres(
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
        limit: Int,
    ): List<TopGenre> = ranked(
        groups(range, events, tracks) { _, label ->
            label.genre?.takeIf { genre -> genre.isNotBlank() }
        },
    ).map { (name, group) ->
        TopGenre(
            name = name,
            listeningMs = group.listeningMs,
            plays = group.plays,
            artworkHash = group.artworkHash,
        )
    }.take(limit)

    fun heatmap(
        range: StatsRange,
        events: List<PlayEventEntity>,
        today: LocalDate,
        firstDayOfWeek: DayOfWeek,
    ): List<HeatmapCell> {
        val end = if (range.allTime || range.year == today.year) {
            today
        } else {
            LocalDate.of(range.year ?: today.year, 12, 31)
        }
        val start = end.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
            .minusWeeks(HEATMAP_WEEKS - 1L)
        val totals = eventsIn(range, events)
            .groupBy { event -> eventLocalDate(event) }
            .mapValues { (_, dayEvents) ->
                dayEvents.sumOf { event -> event.listenedMs.coerceAtLeast(0L) }
            }
        return (0 until HEATMAP_WEEKS * 7).map { offset ->
            val date = start.plusDays(offset.toLong())
            HeatmapCell(localDate = date, listeningMs = totals[date] ?: 0L)
        }
    }

    fun currentStreakDays(events: List<PlayEventEntity>, today: LocalDate): Int {
        val days = events.filterNot { event -> event.skipped }
            .map { event -> eventLocalDate(event) }
            .toSet()
        var day = if (today in days) today else today.minusDays(1)
        if (day !in days) {
            return 0
        }
        var streak = 0
        while (day in days) {
            streak++
            day = day.minusDays(1)
        }
        return streak
    }

    fun longestStreakDays(year: Int, events: List<PlayEventEntity>): Int {
        val days = events.asSequence()
            .filterNot { event -> event.skipped }
            .map { event -> eventLocalDate(event) }
            .filter { date -> date.year == year }
            .distinct()
            .sorted()
            .toList()
        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        for (day in days) {
            val last = previous
            run = if (last != null && last.plusDays(1) == day) run + 1 else 1
            if (run > longest) {
                longest = run
            }
            previous = day
        }
        return longest
    }

    fun topTrackId(
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
    ): String? = ranked(
        groups(range, events, tracks) { event, _ -> event.trackId },
    ).firstOrNull()?.first

    fun topAlbumKey(
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
    ): String? = ranked(
        groups(range, events, tracks) { _, label ->
            albumKey(label.albumArtist, label.artist, label.album)
        },
    ).firstOrNull()?.first

    fun trackArtist(
        trackId: String,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
    ): String = tracks[trackId]?.artist
        ?: events.firstOrNull { event -> event.trackId == trackId }?.artistSnapshot.orEmpty()

    fun albumArtist(
        key: String,
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
    ): String {
        for (event in eventsIn(range, events)) {
            if (event.skipped) {
                continue
            }
            val label = labelFor(event, tracks)
            if (albumKey(label.albumArtist, label.artist, label.album) == key) {
                return label.albumArtist
            }
        }
        return ""
    }

    fun availableYears(events: List<PlayEventEntity>, today: LocalDate): List<Int> {
        val years = events.filterNot { event -> event.skipped }
            .map { event -> eventLocalDate(event).year }
            .toMutableSet()
        years += today.year
        return years.sortedDescending()
    }

    fun recentlyPlayedAlbums(
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
        limit: Int,
    ): List<AlbumSummary> {
        val liveAlbums = tracks.values.groupBy { track ->
            albumKey(track.albumArtist, track.artist, track.album)
        }
        val seen = mutableSetOf<String>()
        val result = mutableListOf<AlbumSummary>()
        for (event in events.asSequence()
            .filterNot { candidate -> candidate.skipped }
            .sortedByDescending { candidate -> candidate.playedAtUtc }) {
            val label = labelFor(event, tracks)
            val key = albumKey(label.albumArtist, label.artist, label.album)
            if (!seen.add(key)) {
                continue
            }
            val live = liveAlbums[key]
            result += if (live != null) {
                AlbumSummary(
                    key = key,
                    title = label.album,
                    albumArtist = label.albumArtist,
                    year = live.firstNotNullOfOrNull { track -> track.year },
                    artworkHash = live.firstNotNullOfOrNull { track -> track.artworkHash },
                    trackCount = live.size,
                    totalDurationMs = live.sumOf { track -> track.durationMs },
                )
            } else {
                AlbumSummary(
                    key = key,
                    title = label.album,
                    albumArtist = label.albumArtist,
                    year = null,
                    artworkHash = label.artworkHash,
                    trackCount = 0,
                    totalDurationMs = 0L,
                )
            }
            if (result.size == limit) {
                break
            }
        }
        return result
    }

    /** Continue falls back to recently added tracks grouped into their albums. */
    fun fallbackContinueAlbums(
        recentTracks: List<Track>,
        albums: List<AlbumSummary>,
        limit: Int,
    ): List<AlbumSummary> {
        val known = albums.associateBy { album -> album.key }
        val seen = mutableSetOf<String>()
        val result = mutableListOf<AlbumSummary>()
        for (track in recentTracks) {
            val key = albumKey(track.albumArtist, track.artist, track.album)
            if (!seen.add(key)) {
                continue
            }
            result += known[key] ?: AlbumSummary(
                key = key,
                title = track.album,
                albumArtist = track.albumArtist.ifEmpty { track.artist },
                year = track.year,
                artworkHash = track.artworkHash,
                trackCount = 1,
                totalDurationMs = track.durationMs,
            )
            if (result.size == limit) {
                break
            }
        }
        return result
    }

    fun weekStart(today: LocalDate, firstDayOfWeek: DayOfWeek): LocalDate =
        today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))

    private fun comparison(
        range: StatsRange,
        events: List<PlayEventEntity>,
        today: LocalDate,
    ): Comparison? {
        if (range.allTime || range.year == null) {
            return null
        }
        val currentStart = LocalDate.of(range.year, 1, 1)
        val currentEndExclusive = when {
            range.year < today.year -> currentStart.plusYears(1)
            range.year == today.year -> today.plusDays(1)
            else -> currentStart.plusYears(1)
        }
        val length = ChronoUnit.DAYS.between(currentStart, currentEndExclusive).coerceAtLeast(1L)
        val previousStart = currentStart.minusDays(length.toLong())
        val current = events.filter { event ->
            val date = eventLocalDate(event)
            !date.isBefore(currentStart) && date.isBefore(currentEndExclusive)
        }
        val previous = events.filter { event ->
            val date = eventLocalDate(event)
            !date.isBefore(previousStart) && date.isBefore(currentStart)
        }
        val currentListening = current.sumOf { event -> event.listenedMs.coerceAtLeast(0L) }
        val previousListening = previous.sumOf { event -> event.listenedMs.coerceAtLeast(0L) }
        val previousPlays = previous.count { event -> !event.skipped }
        if (previousPlays == 0 || previousListening == 0L) {
            return null
        }
        return Comparison((currentListening - previousListening) * 100.0 / previousListening)
    }

    private fun groups(
        range: StatsRange,
        events: List<PlayEventEntity>,
        tracks: Map<String, TrackEntity>,
        key: (PlayEventEntity, Label) -> String?,
    ): Map<String, Group> {
        val result = linkedMapOf<String, Group>()
        for (event in eventsIn(range, events)) {
            if (event.skipped) {
                continue
            }
            val label = labelFor(event, tracks)
            val groupKey = key(event, label) ?: continue
            val group = result[groupKey]
            if (group == null) {
                result[groupKey] = Group(
                    label = label,
                    listeningMs = event.listenedMs.coerceAtLeast(0L),
                    plays = 1,
                    artworkHash = label.artworkHash,
                )
            } else {
                result[groupKey] = group.copy(
                    listeningMs = group.listeningMs + event.listenedMs.coerceAtLeast(0L),
                    plays = group.plays + 1,
                    artworkHash = group.artworkHash ?: label.artworkHash,
                )
            }
        }
        return result
    }

    private fun ranked(groups: Map<String, Group>): List<Pair<String, Group>> =
        groups.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Group>> { entry -> entry.value.listeningMs }
                    .thenByDescending { entry -> entry.value.plays }
                    .thenBy { entry -> entry.key.lowercase() },
            )
            .map { entry -> entry.key to entry.value }

    private fun labelFor(event: PlayEventEntity, tracks: Map<String, TrackEntity>): Label {
        val track = tracks[event.trackId]
        return if (track == null) {
            Label(
                title = event.titleSnapshot,
                artist = event.artistSnapshot,
                albumArtist = event.artistSnapshot,
                album = event.albumSnapshot,
                genre = event.genreSnapshot,
                artworkHash = event.artworkHashSnapshot,
            )
        } else {
            Label(
                title = track.title,
                artist = track.artist,
                albumArtist = track.albumArtist.ifEmpty { track.artist },
                album = track.album,
                genre = track.genre,
                artworkHash = track.artworkHash,
            )
        }
    }

    private data class Label(
        val title: String,
        val artist: String,
        val albumArtist: String,
        val album: String,
        val genre: String?,
        val artworkHash: String?,
    )

    private data class Group(
        val label: Label,
        val listeningMs: Long,
        val plays: Int,
        val artworkHash: String?,
    )

    private data class Comparison(val percent: Double)

    private const val HEATMAP_WEEKS = 12
}
