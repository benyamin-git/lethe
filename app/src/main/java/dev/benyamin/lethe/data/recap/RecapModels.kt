package dev.benyamin.lethe.data.recap

/** A year of listening split into the five story pages the recap shows. */
data class Recap(
    val year: Int,
    val pages: List<RecapPage>,
)

sealed interface RecapPage {

    val year: Int

    data class TotalTime(
        override val year: Int,
        val listeningMs: Long,
        val plays: Int,
        val artists: Int,
        val albums: Int,
        val longestStreakDays: Int,
        val topArtist: RecapArtist?,
        val topSong: RecapSong?,
        val topAlbum: RecapAlbum?,
    ) : RecapPage

    data class TopArtist(
        override val year: Int,
        val artist: RecapArtist,
    ) : RecapPage

    data class TopSong(
        override val year: Int,
        val song: RecapSong,
    ) : RecapPage

    data class TopAlbum(
        override val year: Int,
        val album: RecapAlbum,
    ) : RecapPage

    data class StreakAndSummary(
        override val year: Int,
        val longestStreakDays: Int,
        val artists: Int,
        val albums: Int,
        val plays: Int,
    ) : RecapPage
}

data class RecapArtist(
    val name: String,
    val plays: Int,
    val listeningMs: Long,
    val artworkHash: String?,
)

data class RecapSong(
    /** Null when the track is gone; the page then hides its Play action. */
    val trackId: String?,
    val title: String,
    val artist: String,
    val plays: Int,
    val artworkHash: String?,
)

data class RecapAlbum(
    val title: String,
    val artist: String,
    val plays: Int,
    val artworkHash: String?,
)
