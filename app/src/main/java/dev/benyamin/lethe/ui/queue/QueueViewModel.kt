package dev.benyamin.lethe.ui.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.Track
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

data class QueueActions(
    val select: (String) -> Unit,
    val close: () -> Unit,
)

@HiltViewModel
class QueueViewModel @Inject constructor(
    private val playbackController: PlaybackController,
    queueRepository: QueueRepository,
) : ViewModel() {

    val state: StateFlow<QueueUiState> = combine(
        queueRepository.observeEntries(),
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
        playbackController.playQueueItem(itemId)
    }
}
