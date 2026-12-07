package dev.benyamin.lethe.data.stats

import java.time.LocalDate

/** A dashboard range: one local year, or everything on record. */
data class StatsRange(val year: Int?, val allTime: Boolean) {

    companion object {
        fun currentYear(): StatsRange = StatsRange(LocalDate.now().year, allTime = false)

        fun allTime(): StatsRange = StatsRange(year = null, allTime = true)

        fun year(year: Int): StatsRange = StatsRange(year, allTime = false)
    }
}

data class StatsSummary(
    val listeningMs: Long,
    val plays: Int,
    val artists: Int,
    val albums: Int,
    val currentStreakDays: Int,
    val comparisonPercent: Double?,
    val hasEnoughComparisonData: Boolean,
)

data class TopArtist(
    val name: String,
    val listeningMs: Long,
    val plays: Int,
    val artworkHash: String?,
)

data class TopAlbum(
    val name: String,
    val listeningMs: Long,
    val plays: Int,
    val artworkHash: String?,
)

data class TopTrack(
    val name: String,
    val listeningMs: Long,
    val plays: Int,
    val artworkHash: String?,
)

data class TopGenre(
    val name: String,
    val listeningMs: Long,
    val plays: Int,
    val artworkHash: String?,
)

data class HeatmapCell(
    val localDate: LocalDate,
    val listeningMs: Long,
)

/** Everything the dashboard needs for one range, computed from one event scan. */
data class StatsBundle(
    val range: StatsRange,
    val summary: StatsSummary,
    val topArtists: List<TopArtist>,
    val topAlbums: List<TopAlbum>,
    val topTracks: List<TopTrack>,
    val topGenres: List<TopGenre>,
    val heatmap: List<HeatmapCell>,
)
