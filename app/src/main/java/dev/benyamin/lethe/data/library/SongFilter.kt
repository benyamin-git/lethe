package dev.benyamin.lethe.data.library

data class SongFilter(
    val genre: String? = null,
    val format: AudioFormat? = null,
    val availability: TrackAvailability? = null,
)

internal val TrackAvailability.queryKey: Int
    get() = when (this) {
        TrackAvailability.Downloaded -> 0
        TrackAvailability.Missing -> 1
        TrackAvailability.Excluded -> 2
    }
