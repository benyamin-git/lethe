package dev.benyamin.lethe.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.artwork.albumArtwork
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.playback.PlaybackController
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlbumUiState(
    val key: String = "",
    val title: String = "",
    val albumArtist: String = "",
    val year: Int? = null,
    val artworkHash: String? = null,
    val tracks: List<Track> = emptyList(),
    val totalDurationMs: Long = 0L,
)

@HiltViewModel
class AlbumViewModel @Inject constructor(
    libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
    private val exclusions: ExclusionRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val key: String = savedStateHandle.get<String>(KEY_ARG).orEmpty()

    val state: StateFlow<AlbumUiState> = libraryRepository.albumTracks(key)
        .map { tracks -> albumStateFrom(key, tracks) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AlbumUiState(key = key, title = key.substringAfter('|')),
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

    fun removeAlbumFromDevice() {
        viewModelScope.launch { exclusions.excludeAlbum(key) }
    }
}

internal fun albumStateFrom(key: String, tracks: List<Track>): AlbumUiState {
    val first = tracks.firstOrNull()
        ?: return AlbumUiState(key = key, title = key.substringAfter('|'))
    return AlbumUiState(
        key = key,
        title = first.album,
        albumArtist = first.albumArtist.ifBlank { first.artist },
        year = tracks.firstNotNullOfOrNull { track -> track.year },
        artworkHash = albumArtwork(tracks),
        tracks = tracks,
        totalDurationMs = tracks.sumOf { track -> track.durationMs },
    )
}

private const val KEY_ARG = "key"
