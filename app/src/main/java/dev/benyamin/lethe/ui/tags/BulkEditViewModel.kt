package dev.benyamin.lethe.ui.tags

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.tags.TagPatch
import dev.benyamin.lethe.data.tags.TagRepository
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.work.TagWriteScheduler
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BulkEditError {
    ApplyFailed,
    DeleteFailed,
}

data class BulkEditUiState(
    val selection: SelectionState = SelectionState(),
    val editing: Boolean = false,
    val confirmingDelete: Boolean = false,
    val busy: Boolean = false,
    val error: BulkEditError? = null,
)

/**
 * Activity-scoped selection controller. It is created once by the app shell so
 * the bottom navigation can step aside while a selection is active, and it
 * releases the selection after a successful bulk edit or delete.
 */
@HiltViewModel
class BulkEditViewModel @Inject constructor(
    private val tagRepository: TagRepository,
    private val libraryRepository: LibraryRepository,
    private val tagWriteScheduler: TagWriteScheduler,
) : ViewModel() {

    private val mutableState = MutableStateFlow(BulkEditUiState())
    val state: StateFlow<BulkEditUiState> = mutableState.asStateFlow()

    fun enterSelection(trackId: String) {
        mutableState.update { state ->
            state.copy(
                selection = SelectionState(active = true, selectedIds = setOf(trackId)),
                error = null,
            )
        }
    }

    fun toggle(trackId: String) {
        mutableState.update { state ->
            if (!state.selection.active) {
                return@update state.copy(
                    selection = SelectionState(active = true, selectedIds = setOf(trackId)),
                )
            }
            val ids = if (trackId in state.selection.selectedIds) {
                state.selection.selectedIds - trackId
            } else {
                state.selection.selectedIds + trackId
            }
            state.copy(
                selection = SelectionState(active = ids.isNotEmpty(), selectedIds = ids),
                editing = state.editing && ids.isNotEmpty(),
                confirmingDelete = state.confirmingDelete && ids.isNotEmpty(),
            )
        }
    }

    fun selectAllVisible(trackIds: List<String>) {
        mutableState.update { state ->
            state.copy(
                selection = SelectionState(
                    active = trackIds.isNotEmpty(),
                    selectedIds = trackIds.toSet(),
                ),
                error = null,
            )
        }
    }

    fun clearSelection() {
        mutableState.update { state ->
            state.copy(
                selection = SelectionState(),
                editing = false,
                confirmingDelete = false,
                error = null,
            )
        }
    }

    fun openBulkEdit() {
        mutableState.update { state ->
            if (state.selection.count == 0) {
                state
            } else {
                state.copy(editing = true, confirmingDelete = false, error = null)
            }
        }
    }

    fun closeBulkEdit() {
        mutableState.update { state -> state.copy(editing = false, error = null) }
    }

    fun requestDelete() {
        mutableState.update { state ->
            if (state.selection.count == 0) {
                state
            } else {
                state.copy(confirmingDelete = true, editing = false, error = null)
            }
        }
    }

    fun cancelDelete() {
        mutableState.update { state -> state.copy(confirmingDelete = false, error = null) }
    }

    /** Queues a background rewrite for every selected file, then ends selection. */
    fun writeTags() {
        val current = mutableState.value
        if (current.busy || current.selection.count == 0) {
            return
        }
        current.selection.selectedIds.forEach(tagWriteScheduler::enqueue)
        mutableState.value = current.copy(
            selection = SelectionState(),
            editing = false,
            confirmingDelete = false,
            error = null,
        )
    }

    fun applyBulk(patch: TagPatch) {
        val current = mutableState.value
        if (current.busy || current.selection.count == 0) {
            return
        }
        val ids = current.selection.selectedIds.toList()
        mutableState.update { state -> state.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = runCatching { tagRepository.applyBulk(ids, patch) }
            mutableState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        selection = SelectionState(),
                        editing = false,
                        busy = false,
                        error = null,
                    )
                } else {
                    state.copy(busy = false, error = BulkEditError.ApplyFailed)
                }
            }
        }
    }

    fun confirmDelete() {
        val current = mutableState.value
        if (current.busy || current.selection.count == 0) {
            return
        }
        val ids = current.selection.selectedIds.toList()
        mutableState.update { state -> state.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = runCatching { libraryRepository.deleteTracks(ids) }
            mutableState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        selection = SelectionState(),
                        confirmingDelete = false,
                        busy = false,
                        error = null,
                    )
                } else {
                    state.copy(busy = false, error = BulkEditError.DeleteFailed)
                }
            }
        }
    }
}
