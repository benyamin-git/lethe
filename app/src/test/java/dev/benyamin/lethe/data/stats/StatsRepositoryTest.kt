package dev.benyamin.lethe.data.stats

import dev.benyamin.lethe.data.FakePlayEventDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsRepositoryTest {

    private val today = LocalDate.of(2026, 6, 15)
    private val clock = Clock {
        today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    private val events = FakePlayEventDao()
    private val tracks = FakeTrackDao()
    private val repository = StatsRepository(events, tracks, clock)

    @Test
    fun seededEventsProduceSummaryTopListsStreakAndComparison() = runBlocking {
        tracks.storedById["aria-track"] = trackEntity(
            id = "aria-track",
            title = "Nightfall",
            artist = "Aria Dial",
            album = "Glass Harbor",
            genre = "Dream Pop",
            artworkHash = "aria-art",
        )
        tracks.storedById["north-track"] = trackEntity(
            id = "north-track",
            title = "Static Bloom",
            artist = "North Arc",
            album = "Paper Sun",
            genre = "Indie",
        )
        events.insert(event("aria-1", "aria-track", today.minusDays(4), listenedMs = 120_000L))
        events.insert(event("aria-2", "aria-track", today.minusDays(3), listenedMs = 180_000L))
        events.insert(event("north-1", "north-track", today.minusDays(2), listenedMs = 60_000L))
        events.insert(
            event(
                id = "deleted-1",
                trackId = "deleted-track",
                date = today.minusDays(1),
                listenedMs = 240_000L,
                title = "Old Title",
                artist = "Gone Artist",
                album = "Lost Album",
                genre = "Ambient",
                artworkHash = "old-art",
            ),
        )
        events.insert(
            event(
                id = "aria-skip",
                trackId = "aria-track",
                date = today.minusDays(6),
                listenedMs = 30_000L,
                skipped = true,
            ),
        )
        events.insert(
            event(
                id = "previous",
                trackId = "aria-track",
                date = today.minusMonths(10),
                listenedMs = 315_000L,
            ),
        )

        val bundle = repository.bundle(StatsRange.year(2026)).first()

        assertEquals(630_000L, bundle.summary.listeningMs)
        assertEquals(4, bundle.summary.plays)
        assertEquals(3, bundle.summary.artists)
        assertEquals(3, bundle.summary.albums)
        assertEquals(4, bundle.summary.currentStreakDays)
        assertTrue(bundle.summary.hasEnoughComparisonData)
        assertEquals(100.0, bundle.summary.comparisonPercent ?: 0.0, 0.01)

        assertEquals(
            listOf("Aria Dial", "Gone Artist", "North Arc"),
            bundle.topArtists.map { artist -> artist.name },
        )
        assertEquals(300_000L, bundle.topArtists.first().listeningMs)
        assertEquals("aria-art", bundle.topArtists.first().artworkHash)

        assertEquals(
            listOf("Glass Harbor", "Lost Album", "Paper Sun"),
            bundle.topAlbums.map { album -> album.name },
        )
        assertEquals(
            listOf("Nightfall", "Old Title", "Static Bloom"),
            bundle.topTracks.map { track -> track.name },
        )
        assertEquals(
            listOf("Dream Pop", "Ambient", "Indie"),
            bundle.topGenres.map { genre -> genre.name },
        )
        assertEquals("old-art", bundle.topTracks[1].artworkHash)

        assertEquals(84, bundle.heatmap.size)
        assertEquals(
            listOf(2026, 2025),
            repository.availableYears().first(),
        )
        val allTime = repository.bundle(StatsRange.allTime()).first()
        assertEquals(945_000L, allTime.summary.listeningMs)
        assertFalse(allTime.summary.hasEnoughComparisonData)
        assertNull(allTime.summary.comparisonPercent)
    }

    @Test
    fun missingPreviousPeriodShowsNotEnoughData() = runBlocking {
        events.insert(event("only", "aria-track", today, listenedMs = 60_000L))

        val summary = repository.summary(StatsRange.year(2026)).first()

        assertEquals(60_000L, summary.listeningMs)
        assertFalse(summary.hasEnoughComparisonData)
        assertNull(summary.comparisonPercent)
    }

    @Test
    fun topListsUseLiveMetadataAndFallBackToSnapshots() = runBlocking {
        tracks.storedById["live"] = trackEntity(
            id = "live",
            title = "Corrected Title",
            artist = "Corrected Artist",
            album = "Corrected Album",
            genre = "Corrected Genre",
            artworkHash = "live-art",
        )
        events.insert(
            event("live-play", "live", today, listenedMs = 120_000L, title = "Snapshot Title"),
        )
        events.insert(
            event(
                id = "gone-play",
                trackId = "gone",
                date = today.minusDays(1),
                listenedMs = 60_000L,
                title = "Gone Title",
                artist = "Gone Artist",
                album = "Gone Album",
                genre = "Gone Genre",
                artworkHash = "gone-art",
            ),
        )

        val bundle = repository.bundle(StatsRange.year(2026)).first()

        assertEquals("Corrected Artist", bundle.topArtists.first().name)
        assertEquals("Corrected Album", bundle.topAlbums.first().name)
        assertEquals("Corrected Title", bundle.topTracks.first().name)
        assertEquals("Gone Title", bundle.topTracks[1].name)
        assertEquals("Gone Genre", bundle.topGenres[1].name)
        assertEquals("gone-art", bundle.topTracks[1].artworkHash)
    }

    @Test
    fun heatmapEndsInTheCurrentLocaleWeek() = runBlocking {
        val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        events.insert(event("today", "aria-track", today, listenedMs = 90_000L))

        val cells = repository.heatmap(StatsRange.year(2026)).first()

        assertEquals(84, cells.size)
        assertEquals(firstDay, cells.first().localDate.dayOfWeek)
        assertEquals(90_000L, cells.first { cell -> cell.localDate == today }.listeningMs)
        assertEquals(1, cells.count { cell -> cell.listeningMs > 0L })
    }

    @Test
    fun recentAlbumsAreDistinctMostRecentAndKeepDeletedSnapshots() = runBlocking {
        tracks.storedById["a1"] = trackEntity(
            id = "a1",
            artist = "Aria Dial",
            albumArtist = "Aria Dial",
            album = "Glass Harbor",
            artworkHash = "fresh-art",
        )
        tracks.storedById["a2"] = trackEntity(
            id = "a2",
            artist = "Aria Dial",
            albumArtist = "Aria Dial",
            album = "Glass Harbor",
        )
        events.insert(
            event(
                "a-old",
                "a1",
                today.minusDays(3),
                title = "Old Snapshot",
                artist = "Old Snapshot Artist",
                album = "Old Snapshot Album",
            ),
        )
        events.insert(event("gone", "gone", today.minusDays(2), album = "Lost Album", artist = "Gone Artist"))
        events.insert(event("a-new", "a1", today.minusDays(1), album = "Glass Harbor"))

        val albums = repository.recentlyPlayedAlbums(6).first()

        assertEquals(listOf("Aria Dial|Glass Harbor", "Gone Artist|Lost Album"), albums.map { it.key })
        assertEquals(2, albums.first().trackCount)
        assertEquals("fresh-art", albums.first().artworkHash)
        assertEquals(0, albums[1].trackCount)
    }

    @Test
    fun fallbackContinueAlbumsGroupAndDedupeRecentlyAddedTracks() {
        val recent = listOf(
            track(id = "one", album = "First", artist = "A"),
            track(id = "two", album = "First", artist = "A"),
            track(id = "three", album = "Second", artist = "B"),
            track(id = "four", album = "Third", artist = "C"),
        )
        val albums = listOf(
            album("A|First", "First", "A", trackCount = 2),
            album("B|Second", "Second", "B", trackCount = 1),
        )

        val fallback = fallbackContinueAlbums(recent, albums, limit = 2)

        assertEquals(listOf("A|First", "B|Second"), fallback.map { it.key })
        assertEquals(2, fallback.first().trackCount)
        assertEquals("C|Third", fallbackContinueAlbums(recent, albums, limit = 3).last().key)
        assertEquals(1, fallbackContinueAlbums(recent, albums, limit = 3).last().trackCount)
    }

    private fun event(
        id: String,
        trackId: String,
        date: LocalDate,
        listenedMs: Long = 60_000L,
        skipped: Boolean = false,
        title: String = "Song",
        artist: String = "Artist",
        album: String = "Album",
        genre: String? = "Rock",
        artworkHash: String? = null,
    ): PlayEventEntity = PlayEventEntity(
        id = id,
        trackId = trackId,
        deviceId = "device",
        playedAtUtc = date.atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
        offsetMinutes = 0,
        durationMs = 240_000L,
        listenedMs = listenedMs,
        completed = false,
        skipped = skipped,
        titleSnapshot = title,
        artistSnapshot = artist,
        albumSnapshot = album,
        genreSnapshot = genre,
        artworkHashSnapshot = artworkHash,
        createdAt = 0L,
        synced = false,
    )

    private fun track(id: String, album: String, artist: String): Track = Track(
        id = id,
        title = id,
        artist = artist,
        album = album,
        albumArtist = artist,
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = dev.benyamin.lethe.data.library.AudioFormat.Flac,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/$id.flac",
        filePath = "/music/$id.flac",
        fileSize = 1L,
        blobHash = "blob-$id",
        artworkHash = null,
        addedAt = 1L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )

    private fun album(key: String, title: String, artist: String, trackCount: Int): AlbumSummary =
        AlbumSummary(
            key = key,
            title = title,
            albumArtist = artist,
            year = 2026,
            artworkHash = null,
            trackCount = trackCount,
            totalDurationMs = 180_000L,
        )
}
