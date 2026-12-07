package dev.benyamin.lethe.ui.conflicts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.sync.ConflictRepository
import dev.benyamin.lethe.data.sync.ConflictResolver
import dev.benyamin.lethe.data.sync.ConflictUi
import dev.benyamin.lethe.data.sync.FieldChoice
import dev.benyamin.lethe.data.sync.Resolution
import dev.benyamin.lethe.data.sync.ResolutionResult
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.navigation.CONFLICT_ID_ARG
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ConflictInboxUiState(
    val conflicts: List<ConflictUi> = emptyList(),
    val loaded: Boolean = false,
)

data class ConflictInboxActions(
    val back: () -> Unit,
    val open: (String) -> Unit,
)

@HiltViewModel
class ConflictInboxViewModel @Inject constructor(
    repository: ConflictRepository,
) : ViewModel() {

    val state: StateFlow<ConflictInboxUiState> = repository.observeAll()
        .map { conflicts -> ConflictInboxUiState(conflicts = conflicts, loaded = true) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ConflictInboxUiState(),
        )
}

enum class ConflictDetailError {
    Missing,
    AlreadyChanged,
    Offline,
    TokenRejected,
    Server,
    Unknown,
}

data class ConflictDetailUiState(
    val conflict: ConflictUi? = null,
    val loaded: Boolean = false,
    val choices: Map<String, FieldChoice> = emptyMap(),
    val orderChoice: FieldChoice = FieldChoice.Mine,
    val busy: Boolean = false,
    val error: ConflictDetailError? = null,
    val resolved: Boolean = false,
)

data class ConflictDetailActions(
    val back: () -> Unit,
    val chooseField: (String, FieldChoice) -> Unit,
    val chooseOrder: (FieldChoice) -> Unit,
    val keepMine: () -> Unit,
    val keepServer: () -> Unit,
    val applyChoices: () -> Unit,
    val restore: () -> Unit,
    val deleteEverywhere: () -> Unit,
    val dismissError: () -> Unit,
)

@HiltViewModel
class ConflictDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    repository: ConflictRepository,
    private val resolver: ConflictResolver,
) : ViewModel() {

    private val conflictId: String = checkNotNull(savedStateHandle[CONFLICT_ID_ARG])

    private val _state = MutableStateFlow(ConflictDetailUiState())
    val state: StateFlow<ConflictDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observe(conflictId).collect { conflict ->
                _state.update { current ->
                    val fields = conflict?.fields.orEmpty()
                    val choices = fields.associate { field ->
                        field.field to (current.choices[field.field] ?: FieldChoice.Mine)
                    }
                    current.copy(
                        conflict = conflict,
                        loaded = true,
                        choices = choices,
                    )
                }
            }
        }
    }

    fun chooseField(field: String, choice: FieldChoice) {
        _state.update {
            it.copy(choices = it.choices + (field to choice), error = null)
        }
    }

    fun chooseOrder(choice: FieldChoice) {
        _state.update { it.copy(orderChoice = choice, error = null) }
    }

    fun keepMine() = resolve(Resolution.KeepAllMine)

    fun keepServer() = resolve(Resolution.KeepAllServer)

    fun applyChoices() {
        val conflict = _state.value.conflict ?: return
        val choices = _state.value.choices.toMutableMap()
        if (conflict.playlistOrder != null) {
            choices["order"] = _state.value.orderChoice
        }
        resolve(Resolution.PerField(choices))
    }

    fun restore() = resolve(Resolution.RestoreTrack)

    fun deleteEverywhere() = resolve(Resolution.ConfirmDeletion)

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    private fun resolve(resolution: Resolution) {
        if (_state.value.busy) {
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            when (val result = resolver.resolve(conflictId, resolution)) {
                ResolutionResult.Resolved -> _state.update {
                    it.copy(busy = false, resolved = true)
                }
                ResolutionResult.Missing -> _state.update {
                    it.copy(busy = false, error = ConflictDetailError.Missing)
                }
                ResolutionResult.Stale -> _state.update {
                    it.copy(busy = false, error = ConflictDetailError.AlreadyChanged)
                }
                is ResolutionResult.Failure -> _state.update {
                    it.copy(busy = false, error = result.error.toError())
                }
            }
        }
    }

    private fun SyncError.toError(): ConflictDetailError = when (this) {
        SyncError.Offline, is SyncError.Network -> ConflictDetailError.Offline
        SyncError.TokenRevoked -> ConflictDetailError.TokenRejected
        is SyncError.Http -> ConflictDetailError.Server
        is SyncError.InvalidResponse -> ConflictDetailError.Unknown
    }
}
