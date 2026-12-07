package dev.benyamin.lethe.dev

import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity

/**
 * Debug-only reference library for performance work. Everything is generated
 * from the index, so two runs seed exactly the same rows.
 */
object SeedDatabase {

    const val TRACK_COUNT = 10_000
    const val ALBUM_COUNT = 1_000
    const val ARTIST_COUNT = 96
    const val PLAY_EVENT_COUNT = 5_000

    private const val TRACKS_PER_ALBUM = TRACK_COUNT / ALBUM_COUNT
    private const val BASE_TIME = 1_735_689_600_000L // 2025-01-01T00:00:00Z
    private const val DAY_MS = 86_400_000L

    private val adjectives = listOf(
        "Glass", "Night", "Paper", "Low", "Sable", "Quiet", "Golden", "Static",
        "Velvet", "Hollow", "Amber", "Coastal", "Silver", "Distant", "Marble", "Wild",
    )

    private val genres = listOf(
        "Dream Pop", "Ambient", "Shoegaze", "Post Rock", "Electronic", "Folk",
        "Jazz", "Modern Classical", "Trip Hop", "Indie Rock", "Downtempo", "Soul",
    )

    fun trackAt(index: Int): TrackEntity {
        require(index in 0 until TRACK_COUNT)
        val albumIndex = index / TRACKS_PER_ALBUM
        val artist = "Artist %03d".format(albumIndex % ARTIST_COUNT)
        val album = "Album %04d".format(albumIndex)
        val title = "%s Track %05d".format(adjectives[index % adjectives.size], index)
        val relativePath = "Seed/$artist/$album/%05d %s.flac".format(index, title)
        val format = if (index % 3 == 0) "mp3" else "flac"
        return TrackEntity(
            id = "seed-track-%05d".format(index),
            title = title,
            artist = artist,
            album = album,
            albumArtist = artist,
            year = 1970 + (albumIndex % 55),
            trackNo = (index % TRACKS_PER_ALBUM) + 1,
            discNo = 1,
            genre = genres[albumIndex % genres.size],
            composer = null,
            comment = null,
            durationMs = 150_000L + (index % 181) * 1_000L,
            format = format,
            sampleRate = 44_100,
            channels = 2,
            bitRate = if (format == "mp3") 320_000 else 1_411_200,
            relativePath = relativePath,
            filePath = "/storage/emulated/0/Music/$relativePath",
            fileSize = 4_000_000L + index,
            blobHash = "blob-%05d".format(index),
            artworkHash = "art-%04d".format(albumIndex),
            importedAt = BASE_TIME,
            addedAt = BASE_TIME - index * 60_000L,
            updatedAt = BASE_TIME,
            lastPlayedAt = null,
            baseRevision = null,
            dirty = false,
            deletedAt = null,
        )
    }

    fun playEventAt(index: Int): PlayEventEntity {
        require(index in 0 until PLAY_EVENT_COUNT)
        val track = trackAt((index * 2) % TRACK_COUNT)
        val playedAt = BASE_TIME - (index % 365) * DAY_MS - (index / 365) * 3_600_000L
        val completed = index % 4 != 3
        return PlayEventEntity(
            id = "seed-event-%05d".format(index),
            trackId = track.id,
            deviceId = "seed-device",
            playedAtUtc = playedAt,
            offsetMinutes = 0,
            durationMs = track.durationMs,
            listenedMs = if (completed) track.durationMs * 9 / 10 else track.durationMs / 4,
            completed = completed,
            skipped = !completed,
            titleSnapshot = track.title,
            artistSnapshot = track.artist,
            albumSnapshot = track.album,
            genreSnapshot = track.genre,
            artworkHashSnapshot = track.artworkHash,
            createdAt = playedAt + track.durationMs,
            synced = true,
        )
    }

    suspend fun seed(database: LetheDatabase) {
        repeat((TRACK_COUNT + CHUNK - 1) / CHUNK) { chunk ->
            val from = chunk * CHUNK
            val to = minOf(from + CHUNK, TRACK_COUNT)
            database.trackDao().upsertAll((from until to).map(::trackAt))
        }
        repeat((PLAY_EVENT_COUNT + CHUNK - 1) / CHUNK) { chunk ->
            val from = chunk * CHUNK
            val to = minOf(from + CHUNK, PLAY_EVENT_COUNT)
            database.playEventDao().insertAll((from until to).map(::playEventAt))
        }
    }

    private const val CHUNK = 500
}
