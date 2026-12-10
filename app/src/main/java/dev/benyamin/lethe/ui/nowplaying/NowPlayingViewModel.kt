package dev.benyamin.lethe.ui.nowplaying

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.settings.SettingsRepository
import dev.benyamin.lethe.playback.PlaybackController
import dev.benyamin.lethe.playback.QueueRepository
import dev.benyamin.lethe.playback.RepeatMode
import dev.benyamin.lethe.playback.UnavailableTrack
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NowPlayingUiState(
    val track: Track? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
    val keepScreenOn: Boolean = false,
)

data class NowPlayingActions(
    val playPause: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val seek: (Long) -> Unit,
    val toggleShuffle: () -> Unit,
    val cycleRepeat: () -> Unit,
    val openQueue: () -> Unit,
    val openTags: () -> Unit,
    val toggleFavourite: (Boolean) -> Unit = {},
)

@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    private val playbackController: PlaybackController,
    queueRepository: QueueRepository,
    settingsRepository: SettingsRepository,
    private val libraryRepository: LibraryRepository,
    private val exclusions: ExclusionRepository,
) : ViewModel() {

    val unavailable: StateFlow<UnavailableTrack?> = playbackController.unavailable

    val state: StateFlow<NowPlayingUiState> = combine(
        playbackController.state(),
        queueRepository.observeEntries(),
        settingsRepository.playback,
    ) { playback, entries, settings ->
        val track = playback.currentTrackId
            ?.let { id -> entries.firstOrNull { entry -> entry.track.id == id } }
            ?.track
        NowPlayingUiState(
            track = track,
            isPlaying = playback.isPlaying,
            positionMs = playback.positionMs,
            durationMs = if (playback.durationMs > 0) {
                playback.durationMs
            } else {
                track?.durationMs ?: 0L
            },
            shuffle = playback.shuffle,
            repeat = playback.repeat,
            keepScreenOn = settings.keepScreenOnInNowPlaying,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NowPlayingUiState(),
    )

    fun togglePlayPause() {
        playbackController.togglePlayPause()
    }

    fun next() {
        playbackController.next()
    }

    fun previous() {
        playbackController.previous()
    }

    fun seek(positionMs: Long) {
        playbackController.seekTo(positionMs)
    }

    fun toggleShuffle() {
        playbackController.setShuffle(!state.value.shuffle)
    }

    fun cycleRepeat() {
        playbackController.cycleRepeat()
    }

    fun setFavourite(trackId: String, favourite: Boolean) {
        viewModelScope.launch {
            libraryRepository.setFavourite(trackId, favourite)
        }
    }

    fun dismissUnavailable() {
        playbackController.dismissUnavailable()
    }

    fun clearQueue() {
        playbackController.clearQueue()
    }

    fun downloadUnavailableTrack() {
        val trackId = unavailable.value?.trackId ?: return
        viewModelScope.launch {
            exclusions.restoreTrack(trackId)
            playbackController.dismissUnavailable()
        }
    }

    fun removeUnavailableTrack() {
        val trackId = unavailable.value?.trackId ?: return
        viewModelScope.launch {
            val result = runCatching {
                libraryRepository.deleteTracks(listOf(trackId))
            }
            if (result.isSuccess) {
                playbackController.dismissUnavailable()
            }
        }
    }
}
