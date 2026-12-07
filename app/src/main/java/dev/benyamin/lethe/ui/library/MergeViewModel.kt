package dev.benyamin.lethe.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.MergeChoice
import dev.benyamin.lethe.data.library.MergeManager
import dev.benyamin.lethe.data.library.MergeResult
import dev.benyamin.lethe.data.library.MergeSide
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.data.search.SearchRepository
import dev.benyamin.lethe.data.sync.SyncError
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MergeError {
    Missing,
    NotSynced,
    Conflict,
    Offline,
    TokenRejected,
    Server,
    Unknown,
}

data class MergeUiState(
    val open: Boolean = false,
    val survivor: Track? = null,
    val query: String = "",
    val results: List<Track> = emptyList(),
    val searching: Boolean = false,
    val loser: Track? = null,
    val keepMetadataFrom: MergeSide = MergeSide.Survivor,
    val keepBlobFrom: MergeSide = MergeSide.Survivor,
    val confirming: Boolean = false,
    val busy: Boolean = false,
    val error: MergeError? = null,
)

data class MergeActions(
    val dismiss: () -> Unit,
    val setQuery: (String) -> Unit,
    val choose: (String) -> Unit,
    val setMetadataSide: (MergeSide) -> Unit,
    val setAudioSide: (MergeSide) -> Unit,
    val backToPicker: () -> Unit,
    val requestConfirm: () -> Unit,
    val cancelConfirm: () -> Unit,
    val confirm: () -> Unit,
)

/**
 * Drives the duplicate-track merge sheet: search for the second copy, pick
 * which side supplies metadata and audio, then confirm the removal.
 */
@HiltViewModel
class MergeViewModel @Inject constructor(
    private val trackDao: TrackDao,
    private val searchRepository: SearchRepository,
    private val mergeManager: MergeManager,
) : ViewModel() {

    private val mutableState = MutableStateFlow(MergeUiState())
    val state: StateFlow<MergeUiState> = mutableState.asStateFlow()

    private var searchJob: Job? = null

    fun start(trackId: String) {
        viewModelScope.launch {
            val track = trackDao.getById(trackId)?.toTrack() ?: return@launch
            searchJob?.cancel()
            mutableState.value = MergeUiState(open = true, survivor = track)
        }
    }

    fun setQuery(query: String) {
        mutableState.update { it.copy(query = query, error = null) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            mutableState.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            mutableState.update { it.copy(searching = true) }
            delay(SEARCH_DEBOUNCE_MS)
            val songs = searchRepository.search(trimmed).first().songs
            if (mutableState.value.query.trim() == trimmed) {
                mutableState.update { current ->
                    current.copy(
                        results = songs.filter { track -> track.id != current.survivor?.id },
                        searching = false,
                    )
                }
            }
        }
    }

    fun choose(trackId: String) {
        val survivor = mutableState.value.survivor ?: return
        if (trackId == survivor.id) {
            return
        }
        viewModelScope.launch {
            val loser = trackDao.getById(trackId)?.toTrack() ?: return@launch
            searchJob?.cancel()
            mutableState.update {
                it.copy(
                    loser = loser,
                    query = "",
                    results = emptyList(),
                    searching = false,
                    keepMetadataFrom = MergeSide.Survivor,
                    keepBlobFrom = MergeSide.Survivor,
                    error = null,
                )
            }
        }
    }

    fun setMetadataSide(side: MergeSide) {
        mutableState.update { it.copy(keepMetadataFrom = side, error = null) }
    }

    fun setAudioSide(side: MergeSide) {
        mutableState.update { it.copy(keepBlobFrom = side, error = null) }
    }

    fun backToPicker() {
        mutableState.update {
            it.copy(loser = null, confirming = false, error = null)
        }
    }

    fun requestConfirm() {
        if (mutableState.value.loser != null) {
            mutableState.update { it.copy(confirming = true) }
        }
    }

    fun cancelConfirm() {
        mutableState.update { it.copy(confirming = false) }
    }

    fun dismiss() {
        if (mutableState.value.busy) {
            return
        }
        searchJob?.cancel()
        mutableState.value = MergeUiState()
    }

    fun confirm() {
        val current = mutableState.value
        val survivor = current.survivor ?: return
        val loser = current.loser ?: return
        if (current.busy) {
            return
        }
        viewModelScope.launch {
            mutableState.update { it.copy(busy = true, confirming = false, error = null) }
            val result = mergeManager.merge(
                MergeChoice(
                    survivorId = survivor.id,
                    loserId = loser.id,
                    keepMetadataFrom = current.keepMetadataFrom,
                    keepBlobFrom = current.keepBlobFrom,
                ),
            )
            when (result) {
                is MergeResult.Success -> mutableState.value = MergeUiState()
                MergeResult.Conflict -> mutableState.update {
                    it.copy(
                        busy = false,
                        loser = null,
                        query = "",
                        results = emptyList(),
                        error = MergeError.Conflict,
                    )
                }
                MergeResult.NotSynced -> mutableState.update {
                    it.copy(busy = false, error = MergeError.NotSynced)
                }
                MergeResult.Missing -> mutableState.update {
                    it.copy(busy = false, error = MergeError.Missing)
                }
                is MergeResult.Failure -> mutableState.update {
                    it.copy(busy = false, error = result.error.toMergeError())
                }
            }
        }
    }

    private fun SyncError.toMergeError(): MergeError = when (this) {
        SyncError.Offline, is SyncError.Network -> MergeError.Offline
        SyncError.TokenRevoked -> MergeError.TokenRejected
        is SyncError.Http -> MergeError.Server
        is SyncError.InvalidResponse -> MergeError.Unknown
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}
