package dev.benyamin.lethe.data.recap

import dev.benyamin.lethe.data.FakePlayEventDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.trackEntity
import dev.benyamin.lethe.util.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecapRepositoryTest {

    private val today = LocalDate.of(2026, 6, 15)
    private val clock = Clock {
        today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    private val events = FakePlayEventDao()
    private val tracks = FakeTrackDao()
    private val repository = RecapRepository(events, tracks, clock)

    @Test
    fun yearNeedsOneQualifyingPlay() = runBlocking {
        events.insert(event("skip", "aria-track", LocalDate.of(2026, 3, 1), skipped = true))

        assertNull(repository.load(2026))
        assertNull(repository.load(2025))

        events.insert(event("play", "aria-track", LocalDate.of(2025, 3, 1)))

        assertNull(repository.load(2026))
        assertNotNull(repository.load(2025))
    }

    @Test
    fun eligibleYearBuildsTheFiveStoryPages() = runBlocking {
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
        events.insert(event("aria-1", "aria-track", LocalDate.of(2026, 6, 1), 120_000L))
        events.insert(event("aria-2", "aria-track", LocalDate.of(2026, 6, 2), 180_000L))
        events.insert(
            event(
                id = "gone",
                trackId = "deleted-track",
                date = LocalDate.of(2026, 6, 4),
                listenedMs = 400_000L,
                title = "Old Title",
                artist = "Gone Artist",
                album = "Lost Album",
                genre = "Ambient",
                artworkHash = "old-art",
            ),
        )
        events.insert(event("north", "north-track", LocalDate.of(2026, 6, 5), 60_000L))
        events.insert(
            event(
                id = "skip",
                trackId = "aria-track",
                date = LocalDate.of(2026, 6, 3),
                listenedMs = 30_000L,
                skipped = true,
            ),
        )
        events.insert(event("previous", "aria-track", LocalDate.of(2025, 8, 15), 315_000L))

        val recap = repository.load(2026)

        assertNotNull(recap)
        val pages = recap!!.pages
        assertEquals(5, pages.size)
        assertTrue(pages[0] is RecapPage.TotalTime)
        assertTrue(pages[1] is RecapPage.TopArtist)
        assertTrue(pages[2] is RecapPage.TopSong)
        assertTrue(pages[3] is RecapPage.TopAlbum)
        assertTrue(pages[4] is RecapPage.StreakAndSummary)

        val total = pages[0] as RecapPage.TotalTime
        assertEquals(790_000L, total.listeningMs)
        assertEquals(4, total.plays)
        assertEquals(3, total.artists)
        assertEquals(3, total.albums)
        assertEquals(2, total.longestStreakDays)
        assertEquals("Gone Artist", total.topArtist?.name)
        assertNull(total.topSong?.trackId)
        assertEquals("Old Title", total.topSong?.title)
        assertEquals("Gone Artist", total.topSong?.artist)
        assertEquals("Lost Album", total.topAlbum?.title)
        assertEquals("Gone Artist", total.topAlbum?.artist)

        val artist = (pages[1] as RecapPage.TopArtist).artist
        assertEquals("Gone Artist", artist.name)
        assertEquals(400_000L, artist.listeningMs)
        assertEquals(1, artist.plays)
        assertEquals("old-art", artist.artworkHash)

        val song = (pages[2] as RecapPage.TopSong).song
        assertEquals("Old Title", song.title)
        assertEquals("Gone Artist", song.artist)
        assertEquals(1, song.plays)
        assertEquals("old-art", song.artworkHash)

        val album = (pages[3] as RecapPage.TopAlbum).album
        assertEquals("Lost Album", album.title)
        assertEquals(1, album.plays)

        val streak = pages[4] as RecapPage.StreakAndSummary
        assertEquals(2, streak.longestStreakDays)
        assertEquals(3, streak.artists)
        assertEquals(3, streak.albums)
        assertEquals(4, streak.plays)
    }

    @Test
    fun liveTopSongKeepsItsTrackIdAndLiveMetadata() = runBlocking {
        tracks.storedById["live"] = trackEntity(
            id = "live",
            title = "Corrected Title",
            artist = "Corrected Artist",
            album = "Corrected Album",
            artworkHash = "live-art",
        )
        events.insert(
            event(
                id = "live-play",
                trackId = "live",
                date = LocalDate.of(2026, 6, 10),
                listenedMs = 120_000L,
                title = "Snapshot Title",
                artist = "Snapshot Artist",
                album = "Snapshot Album",
                artworkHash = "snapshot-art",
            ),
        )
        events.insert(
            event(
                id = "gone-play",
                trackId = "gone",
                date = LocalDate.of(2026, 6, 11),
                listenedMs = 60_000L,
                title = "Gone Title",
                artist = "Gone Artist",
                album = "Gone Album",
            ),
        )

        val song = (repository.load(2026)!!.pages[2] as RecapPage.TopSong).song

        assertEquals("live", song.trackId)
        assertEquals("Corrected Title", song.title)
        assertEquals("Corrected Artist", song.artist)
        assertEquals("live-art", song.artworkHash)
    }

    @Test
    fun longestStreakDoesNotRunAcrossYears() = runBlocking {
        events.insert(event("dec", "winter-track", LocalDate.of(2025, 12, 31)))
        events.insert(event("jan-1", "winter-track", LocalDate.of(2026, 1, 1)))
        events.insert(event("jan-2", "winter-track", LocalDate.of(2026, 1, 2)))
        events.insert(event("jan-4", "winter-track", LocalDate.of(2026, 1, 4)))

        val current = repository.load(2026)!!.pages
        val previous = repository.load(2025)!!.pages

        assertEquals(2, (current[0] as RecapPage.TotalTime).longestStreakDays)
        assertEquals(2, (current[4] as RecapPage.StreakAndSummary).longestStreakDays)
        assertEquals(1, (previous[4] as RecapPage.StreakAndSummary).longestStreakDays)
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
}
