package dev.benyamin.lethe.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.FolderSummary
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.playback.PlaybackController
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class FolderUiState(
    val path: String = "",
    val displayName: String = "",
    val subfolders: List<FolderSummary> = emptyList(),
    val tracks: List<Track> = emptyList(),
)

@HiltViewModel
class FolderViewModel @Inject constructor(
    libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val path: String = savedStateHandle.get<String>(PATH_ARG).orEmpty()

    val state: StateFlow<FolderUiState> = combine(
        libraryRepository.folder(path),
        libraryRepository.subfolders(path),
        libraryRepository.folderTracks(path),
    ) { folder, subfolders, tracks ->
        FolderUiState(
            path = path,
            displayName = folder?.displayName ?: path.substringAfterLast('/'),
            subfolders = subfolders,
            tracks = tracks,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FolderUiState(
            path = path,
            displayName = path.substringAfterLast('/'),
        ),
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

private const val PATH_ARG = "path"
