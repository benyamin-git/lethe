package dev.benyamin.lethe.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.artwork.albumArtwork
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.playback.PlaybackController
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ArtistUiState(
    val name: String = "",
    val artworkHash: String? = null,
    val albums: List<AlbumSummary> = emptyList(),
    val tracks: List<Track> = emptyList(),
)

@HiltViewModel
class ArtistViewModel @Inject constructor(
    libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val name: String = savedStateHandle.get<String>(KEY_ARG).orEmpty()

    val state: StateFlow<ArtistUiState> = combine(
        libraryRepository.artistTracks(name),
        libraryRepository.artistAlbums(name),
    ) { tracks, albums ->
        ArtistUiState(
            name = name,
            artworkHash = albumArtwork(tracks)
                ?: albums.firstNotNullOfOrNull { album -> album.artworkHash },
            albums = albums,
            tracks = tracks,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ArtistUiState(name = name),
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
