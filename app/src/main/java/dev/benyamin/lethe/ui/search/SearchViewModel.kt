package dev.benyamin.lethe.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.search.SearchRepository
import dev.benyamin.lethe.data.search.SearchResults
import dev.benyamin.lethe.data.settings.RecentSearchStore
import dev.benyamin.lethe.data.settings.normalizedSearchQuery
import dev.benyamin.lethe.playback.PlaybackController
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val recent: List<String> = emptyList(),
    val results: SearchResults = SearchResults.EMPTY,
    val loading: Boolean = false,
)

sealed interface SearchTarget {
    data class Song(val index: Int) : SearchTarget
    data class Album(val key: String) : SearchTarget
    data class Artist(val name: String) : SearchTarget
    data class Genre(val name: String) : SearchTarget
    data class Playlist(val id: String) : SearchTarget
}

data class SearchActions(
    val onQueryChanged: (String) -> Unit,
    val onSearchSubmitted: (String) -> Unit,
    val clearRecent: () -> Unit,
    val openResult: (SearchTarget) -> Unit,
    val toggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val recentSearchStore: RecentSearchStore,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val results = MutableStateFlow(SearchResults.EMPTY)
    private val loading = MutableStateFlow(false)
    private var searchJob: Job? = null

    val state: StateFlow<SearchUiState> = combine(
        query,
        recentSearchStore.recent,
        results,
        loading,
    ) { currentQuery, recent, currentResults, isLoading ->
        SearchUiState(
            query = currentQuery,
            recent = recent,
            results = currentResults,
            loading = isLoading,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState(),
    )

    fun onQueryChanged(raw: String) {
        query.value = raw
        searchJob?.cancel()

        if (raw.isBlank()) {
            results.value = SearchResults.EMPTY
            loading.value = false
            return
        }

        loading.value = true
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            runSearch(raw)
        }
    }

    fun onSearchSubmitted(raw: String) {
        val normalized = normalizedSearchQuery(raw)
        if (normalized.isEmpty()) {
            return
        }

        query.value = normalized
        searchJob?.cancel()
        loading.value = true
        searchJob = viewModelScope.launch {
            recentSearchStore.record(normalized)
            runSearch(normalized)
        }
    }

    fun clearRecent() {
        viewModelScope.launch { recentSearchStore.clear() }
    }

    fun playSong(index: Int) {
        val songs = results.value.songs
        if (songs.isEmpty()) {
            return
        }
        playbackController.playTracks(songs.map { song -> song.id }, index)
    }

    private suspend fun runSearch(raw: String) {
        val found = runCatching {
            searchRepository.search(raw).first()
        }.getOrDefault(SearchResults.EMPTY)

        if (normalizedSearchQuery(query.value) == normalizedSearchQuery(raw)) {
            results.value = found
            loading.value = false
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 200L
    }
}
