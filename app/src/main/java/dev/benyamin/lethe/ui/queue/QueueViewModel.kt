package dev.benyamin.lethe.ui.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.playlist.PlaylistRepository
import dev.benyamin.lethe.data.playlist.QueuePlaylistMapper
import dev.benyamin.lethe.playback.PlaybackController
import dev.benyamin.lethe.playback.QueueRepository
import dev.benyamin.lethe.playback.RepeatMode
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class QueueItemUi(
    val itemId: String,
    val track: Track,
    val isCurrent: Boolean,
)

data class QueueUiState(
    val items: List<QueueItemUi> = emptyList(),
    val currentIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
    val isPlaying: Boolean = false,
)

@HiltViewModel
class QueueViewModel @Inject constructor(
    private val playbackController: PlaybackController,
    private val queueRepository: QueueRepository,
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {

    val state: StateFlow<QueueUiState> = combine(
        queueRepository.observePlaybackEntries(),
        playbackController.state(),
    ) { entries, playback ->
        val items = entries.map { entry ->
            QueueItemUi(
                itemId = entry.item.id,
                track = entry.track,
                isCurrent = entry.track.id == playback.currentTrackId,
            )
        }
        QueueUiState(
            items = items,
            currentIndex = items.indexOfFirst { it.isCurrent },
            shuffle = playback.shuffle,
            repeat = playback.repeat,
            isPlaying = playback.isPlaying,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = QueueUiState(),
    )

    fun select(itemId: String) {
        jumpTo(itemId)
    }

    fun jumpTo(itemId: String) {
        playbackController.playQueueItem(itemId)
    }

    fun remove(itemId: String) {
        playbackController.removeQueueItem(itemId)
    }

    fun move(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) {
            return
        }
        playbackController.moveQueueItem(fromIndex, toIndex)
    }

    fun clear() {
        playbackController.clearQueue()
    }

    /**
     * Saves the queue in play order as a new playlist and returns its ID.
     * The queue can hold the same track more than once, and the playlist
     * keeps those repeats.
     */
    suspend fun saveAsPlaylist(name: String, description: String): String {
        val entries = if (state.value.shuffle) {
            queueRepository.playbackEntries()
        } else {
            queueRepository.entries()
        }
        val playlistId = playlistRepository.create(name.trim(), description.trim())
        val trackIds = QueuePlaylistMapper.trackIds(entries)
        if (trackIds.isNotEmpty()) {
            playlistRepository.addTracks(
                playlistId = playlistId,
                trackIds = trackIds,
                allowDuplicates = true,
                keepRepeats = true,
            )
        }
        return playlistId
    }
}
