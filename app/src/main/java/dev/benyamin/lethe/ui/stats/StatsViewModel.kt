package dev.benyamin.lethe.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.stats.HeatmapCell
import dev.benyamin.lethe.data.stats.StatsRange
import dev.benyamin.lethe.data.stats.StatsRepository
import dev.benyamin.lethe.data.stats.StatsSummary
import dev.benyamin.lethe.data.stats.TopAlbum
import dev.benyamin.lethe.data.stats.TopArtist
import dev.benyamin.lethe.data.stats.TopGenre
import dev.benyamin.lethe.data.stats.TopTrack
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

data class StatsUiState(
    val range: StatsRange = StatsRange.currentYear(),
    val summary: StatsSummary? = null,
    val topArtists: List<TopArtist> = emptyList(),
    val topAlbums: List<TopAlbum> = emptyList(),
    val topTracks: List<TopTrack> = emptyList(),
    val topGenres: List<TopGenre> = emptyList(),
    val heatmap: List<HeatmapCell> = emptyList(),
)

data class StatsActions(
    val selectYear: (Int) -> Unit,
    val selectAllTime: () -> Unit,
    val openRecap: (Int) -> Unit,
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val repository: StatsRepository,
) : ViewModel() {

    private val selectedRange = MutableStateFlow(StatsRange.currentYear())

    val years: StateFlow<List<Int>> = repository.availableYears()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = listOf(LocalDate.now().year),
        )

    val state: StateFlow<StatsUiState> = selectedRange
        .flatMapLatest { range ->
            repository.bundle(range)
                .map { bundle ->
                    StatsUiState(
                        range = range,
                        summary = bundle.summary,
                        topArtists = bundle.topArtists,
                        topAlbums = bundle.topAlbums,
                        topTracks = bundle.topTracks,
                        topGenres = bundle.topGenres,
                        heatmap = bundle.heatmap,
                    )
                }
                .onStart { emit(StatsUiState(range = range)) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StatsUiState(),
        )

    fun selectYear(year: Int) {
        selectedRange.value = StatsRange.year(year)
    }

    fun selectAllTime() {
        selectedRange.value = StatsRange.allTime()
    }
}
