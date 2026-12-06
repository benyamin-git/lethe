package dev.benyamin.lethe.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.playback.PlaybackController
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class GenreUiState(
    val name: String = "",
    val tracks: List<Track> = emptyList(),
)

@HiltViewModel
class GenreViewModel @Inject constructor(
    libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val name: String = savedStateHandle.get<String>(KEY_ARG).orEmpty()

    val state: StateFlow<GenreUiState> = libraryRepository.genreTracks(name)
        .map { tracks -> GenreUiState(name = name, tracks = tracks) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = GenreUiState(name = name),
        )

    fun play() {
        startDetailPlayback(playbackController, state.value.tracks, shuffle = false)
    }

    fun shuffle() {
        startDetailPlayback(playbackController, state.value.tracks, shuffle = true)
    }

    fun playSong(ids: List<String>, startIndex: Int) {
        playbackController.playTracks(ids, startIndex)
    }
}

private const val KEY_ARG = "name"
