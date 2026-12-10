package dev.benyamin.lethe.ui.playlist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.playlist.PlaylistDetail
import dev.benyamin.lethe.data.playlist.PlaylistRepository
import dev.benyamin.lethe.playback.PlaybackController
import dev.benyamin.lethe.ui.detail.startDetailPlayback
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaylistActions(
    val play: () -> Unit,
    val shuffle: () -> Unit,
    val playSong: (ids: List<String>, startIndex: Int) -> Unit,
    val rename: (name: String, description: String) -> Unit,
    val delete: () -> Unit,
    val move: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    val remove: (itemId: String) -> Unit = {},
    val openMerge: (String) -> Unit = {},
    val deleteTrack: (String) -> Unit = {},
    val removeFromDevice: (String) -> Unit = {},
    val downloadTrack: (String) -> Unit = {},
    val toggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
)

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val playbackController: PlaybackController,
    private val exclusions: ExclusionRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val id: String = savedStateHandle.get<String>(KEY_ARG).orEmpty()

    val state: StateFlow<PlaylistDetail?> = playlistRepository.observe(id)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun play() {
        startPlayback(shuffle = false)
    }

    fun shuffle() {
        startPlayback(shuffle = true)
    }

    fun playSong(ids: List<String>, startIndex: Int) {
        playbackController.playTracks(ids, startIndex)
    }

    fun rename(name: String, description: String) {
        viewModelScope.launch {
            playlistRepository.update(id, name, description)
        }
    }

    fun delete() {
        viewModelScope.launch {
            playlistRepository.delete(id)
        }
    }

    fun move(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            playlistRepository.reorderToIndex(id, fromIndex, toIndex)
        }
    }

    fun remove(itemId: String) {
        viewModelScope.launch {
            playlistRepository.removeItem(id, itemId)
        }
    }

    fun removeFromDevice(trackId: String) {
        viewModelScope.launch { exclusions.excludeTrack(trackId) }
    }

    fun downloadTrack(trackId: String) {
        viewModelScope.launch { exclusions.restoreTrack(trackId) }
    }

    private fun startPlayback(shuffle: Boolean) {
        val tracks = state.value?.items?.map { item -> item.track }.orEmpty()
        startDetailPlayback(playbackController, tracks, shuffle)
    }

    private companion object {
        const val KEY_ARG = "id"
    }
}
