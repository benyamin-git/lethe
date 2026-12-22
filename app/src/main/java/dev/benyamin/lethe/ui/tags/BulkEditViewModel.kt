package dev.benyamin.lethe.ui.tags

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.DeleteManager
import dev.benyamin.lethe.data.library.DeleteResult
import dev.benyamin.lethe.data.library.DeleteScope
import dev.benyamin.lethe.data.library.FolderSummary
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.MoveManager
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.normalizeMoveDestination
import dev.benyamin.lethe.data.playlist.PlaylistRepository
import dev.benyamin.lethe.data.tags.BulkField
import dev.benyamin.lethe.data.tags.TagPatch
import dev.benyamin.lethe.data.tags.TagRepository
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.ui.library.toggleIds
import dev.benyamin.lethe.work.TagWriteScheduler
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BulkEditError {
    ApplyFailed,
    DeleteFailed,
    InvalidDestination,
    MoveFailed,
}

data class BulkEditUiState(
    val selection: SelectionState = SelectionState(),
    val editing: Boolean = false,
    val confirmingDelete: Boolean = false,
    val deleteTrackIds: List<String> = emptyList(),
    val deleteTrackCount: Int = 0,
    val deletePlaylistCount: Int = 0,
    val deleteDeviceAvailable: Boolean = false,
    val playlistPicker: Boolean = false,
    val creatingPlaylist: Boolean = false,
    val movePicker: Boolean = false,
    val duplicatePrompt: DuplicatePrompt? = null,
    val playlistError: Boolean = false,
    val busy: Boolean = false,
    val error: BulkEditError? = null,
    val folderMarks: Map<String, Set<String>> = emptyMap(),
    val sharedValues: Map<BulkField, String> = emptyMap(),
)

/** A pending "add anyway?" confirmation for tracks already in a playlist. */
data class DuplicatePrompt(
    val playlistId: String,
    val trackIds: List<String>,
    val duplicateCount: Int,
)

/**
 * Activity-scoped selection controller. It is created once by the app shell so
 * the bottom navigation can step aside while a selection is active, and it
 * releases the selection after a successful bulk edit or delete.
 */
@HiltViewModel
class BulkEditViewModel @Inject constructor(
    private val tagRepository: TagRepository,
    private val playlistRepository: PlaylistRepository,
    private val deleteManager: DeleteManager,
    private val moveManager: MoveManager,
    private val libraryRepository: LibraryRepository,
    private val tagWriteScheduler: TagWriteScheduler,
    private val trackDao: TrackDao,
) : ViewModel() {

    private val mutableState = MutableStateFlow(BulkEditUiState())
    val state: StateFlow<BulkEditUiState> = mutableState.asStateFlow()

    val playlists: StateFlow<List<PlaylistSummary>> = playlistRepository.observeAll()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val moveFolders: StateFlow<List<FolderSummary>> = libraryRepository.allFolders()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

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

    fun enterFolderSelection(folderPath: String) {
        viewModelScope.launch {
            val ids = resolveFolder(folderPath)
            if (ids.isEmpty()) {
                return@launch
            }
            mutableState.update { state ->
                state.copy(
                    selection = SelectionState(active = true, selectedIds = ids),
                    folderMarks = state.folderMarks + (folderPath to ids),
                    error = null,
                )
            }
        }
    }

    fun toggleFolder(folderPath: String) {
        viewModelScope.launch {
            val resolved = mutableState.value.folderMarks[folderPath]
                ?: resolveFolder(folderPath)
            if (resolved.isEmpty()) {
                return@launch
            }
            mutableState.update { state ->
                val ids = state.folderMarks[folderPath] ?: resolved
                val selection = state.selection.toggleIds(ids)
                state.copy(
                    selection = selection,
                    folderMarks = state.folderMarks + (folderPath to ids),
                    editing = state.editing && selection.active,
                    confirmingDelete = state.confirmingDelete && selection.active,
                )
            }
        }
    }

    fun selectFolders(folderPaths: List<String>) {
        viewModelScope.launch {
            val marks = withContext(Dispatchers.IO) {
                folderPaths
                    .associateWith { path ->
                        trackDao.getIdsUnderFolder(path).toSet()
                    }
                    .filterValues { ids -> ids.isNotEmpty() }
            }
            val ids = marks.values.flatten().toSet()
            mutableState.update { state ->
                state.copy(
                    selection = SelectionState(
                        active = ids.isNotEmpty(),
                        selectedIds = ids,
                    ),
                    folderMarks = state.folderMarks + marks,
                    error = null,
                )
            }
        }
    }

    private suspend fun resolveFolder(folderPath: String): Set<String> =
        withContext(Dispatchers.IO) {
            trackDao.getIdsUnderFolder(folderPath).toSet()
        }

    fun clearSelection() {
        mutableState.update { state ->
            state.copy(
                selection = SelectionState(),
                editing = false,
                confirmingDelete = false,
                deleteTrackIds = emptyList(),
                deleteTrackCount = 0,
                deletePlaylistCount = 0,
                deleteDeviceAvailable = false,
                playlistPicker = false,
                creatingPlaylist = false,
                movePicker = false,
                duplicatePrompt = null,
                playlistError = false,
                error = null,
                folderMarks = emptyMap(),
            )
        }
    }

    fun openPlaylistPicker() {
        mutableState.update { state ->
            if (state.selection.count == 0) {
                state
            } else {
                state.copy(
                    playlistPicker = true,
                    creatingPlaylist = false,
                    movePicker = false,
                    duplicatePrompt = null,
                    playlistError = false,
                    editing = false,
                    confirmingDelete = false,
                )
            }
        }
    }

    fun openMovePicker() {
        mutableState.update { state ->
            if (state.selection.count == 0) {
                state
            } else {
                state.copy(
                    movePicker = true,
                    editing = false,
                    confirmingDelete = false,
                    playlistPicker = false,
                    creatingPlaylist = false,
                    duplicatePrompt = null,
                    playlistError = false,
                    error = null,
                )
            }
        }
    }

    fun closeMovePicker() {
        mutableState.update { state ->
            state.copy(movePicker = false, error = null)
        }
    }

    fun moveSelection(destination: String) {
        val current = mutableState.value
        if (current.busy || current.selection.count == 0) {
            return
        }
        val normalized = normalizeMoveDestination(destination)
        if (normalized == null) {
            mutableState.update { state ->
                state.copy(movePicker = true, error = BulkEditError.InvalidDestination)
            }
            return
        }
        val trackIds = current.selection.selectedIds.toList()
        val sourceFolders = current.folderMarks
            .filter { (_, ids) ->
                ids.isNotEmpty() && current.selection.selectedIds.containsAll(ids)
            }
            .keys
            .toList()
        mutableState.update { state -> state.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = runCatching {
                moveManager.move(
                    trackIds = trackIds,
                    destinationFolder = normalized,
                    sourceFolders = sourceFolders,
                )
            }
            mutableState.update { state ->
                val move = result.getOrNull()
                if (move == null || move.failed > 0) {
                    state.copy(busy = false, error = BulkEditError.MoveFailed)
                } else {
                    state.copy(
                        selection = SelectionState(),
                        folderMarks = emptyMap(),
                        movePicker = false,
                        busy = false,
                        error = null,
                    )
                }
            }
        }
    }

    fun closePlaylistPicker() {
        mutableState.update { state ->
            state.copy(playlistPicker = false, playlistError = false)
        }
    }

    fun startCreatingPlaylist() {
        mutableState.update { state ->
            state.copy(playlistPicker = false, creatingPlaylist = true, playlistError = false)
        }
    }

    fun cancelCreatingPlaylist() {
        mutableState.update { state -> state.copy(creatingPlaylist = false, playlistError = false) }
    }

    /** Adds the current selection to an existing playlist, warning on duplicates. */
    fun addSelectionToPlaylist(playlistId: String) {
        val current = mutableState.value
        if (current.busy || current.selection.count == 0) {
            return
        }
        val trackIds = current.selection.selectedIds.toList()
        mutableState.update { state -> state.copy(busy = true, playlistError = false) }
        viewModelScope.launch {
            val result = runCatching { playlistRepository.addTracks(playlistId, trackIds) }
            mutableState.update { state ->
                val addResult = result.getOrNull()
                when {
                    addResult == null -> state.copy(busy = false, playlistError = true)
                    addResult.added == 0 && addResult.duplicates.isEmpty() -> state.copy(
                        busy = false,
                        playlistError = true,
                    )
                    addResult.duplicates.isEmpty() -> state.copy(
                        selection = SelectionState(),
                        playlistPicker = false,
                        busy = false,
                        playlistError = false,
                    )
                    else -> state.copy(
                        playlistPicker = false,
                        duplicatePrompt = DuplicatePrompt(
                            playlistId = playlistId,
                            trackIds = trackIds,
                            duplicateCount = addResult.duplicates.size,
                        ),
                        busy = false,
                    )
                }
            }
        }
    }

    /** Confirms the warning and inserts a second copy of the duplicate tracks. */
    fun confirmDuplicates() {
        val current = mutableState.value
        val prompt = current.duplicatePrompt ?: return
        if (current.busy) {
            return
        }
        mutableState.update { state -> state.copy(busy = true) }
        viewModelScope.launch {
            val result = runCatching {
                playlistRepository.addTracks(
                    playlistId = prompt.playlistId,
                    trackIds = prompt.trackIds,
                    allowDuplicates = true,
                )
            }
            mutableState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        selection = SelectionState(),
                        duplicatePrompt = null,
                        busy = false,
                        playlistError = false,
                    )
                } else {
                    state.copy(
                        duplicatePrompt = null,
                        playlistPicker = true,
                        busy = false,
                        playlistError = true,
                    )
                }
            }
        }
    }

    fun cancelDuplicates() {
        mutableState.update { state -> state.copy(duplicatePrompt = null) }
    }

    /** Creates a playlist and adds the selection in its original order. */
    fun createPlaylistFromSelection(name: String, description: String) {
        val current = mutableState.value
        if (current.busy || current.selection.count == 0) {
            return
        }
        val trackIds = current.selection.selectedIds.toList()
        mutableState.update { state -> state.copy(busy = true, playlistError = false) }
        viewModelScope.launch {
            val result = runCatching {
                val id = playlistRepository.create(name, description)
                playlistRepository.addTracks(id, trackIds)
            }
            mutableState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        selection = SelectionState(),
                        creatingPlaylist = false,
                        busy = false,
                        playlistError = false,
                    )
                } else {
                    state.copy(busy = false, playlistError = true)
                }
            }
        }
    }

    fun openBulkEdit() {
        val current = mutableState.value
        if (current.selection.count == 0) {
            return
        }
        val ids = current.selection.selectedIds.toList()
        mutableState.update { state ->
            state.copy(
                editing = true,
                confirmingDelete = false,
                movePicker = false,
                error = null,
                sharedValues = emptyMap(),
            )
        }
        viewModelScope.launch {
            val shared = runCatching { tagRepository.sharedBulkValues(ids) }
                .getOrDefault(emptyMap())
            mutableState.update { state ->
                if (state.editing && state.selection.selectedIds == ids.toSet()) {
                    state.copy(sharedValues = shared)
                } else {
                    state
                }
            }
        }
    }

    fun closeBulkEdit() {
        mutableState.update { state ->
            state.copy(editing = false, error = null, sharedValues = emptyMap())
        }
    }

    fun requestDelete() {
        prepareDelete(mutableState.value.selection.selectedIds.toList())
    }

    /** Deletes one row from a playlist without entering selection mode. */
    fun requestTrackDelete(trackId: String) {
        prepareDelete(listOf(trackId))
    }

    private fun prepareDelete(trackIds: List<String>) {
        if (trackIds.isEmpty()) {
            return
        }
        mutableState.update { state ->
            state.copy(
                confirmingDelete = true,
                editing = false,
                movePicker = false,
                error = null,
                deleteTrackIds = trackIds,
                deleteTrackCount = trackIds.size,
                deletePlaylistCount = 0,
                deleteDeviceAvailable = false,
            )
        }
        viewModelScope.launch {
            val preview = runCatching { deleteManager.preview(trackIds) }.getOrNull()
            mutableState.update { state ->
                if (state.confirmingDelete && state.deleteTrackIds == trackIds) {
                    state.copy(
                        deleteTrackCount = preview?.trackCount ?: trackIds.size,
                        deletePlaylistCount = preview?.playlistCount ?: 0,
                        deleteDeviceAvailable = preview?.deviceAvailable ?: false,
                    )
                } else {
                    state
                }
            }
        }
    }

    fun cancelDelete() {
        mutableState.update { state ->
            state.copy(
                confirmingDelete = false,
                deleteTrackIds = emptyList(),
                deleteTrackCount = 0,
                deletePlaylistCount = 0,
                error = null,
            )
        }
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

    fun confirmDelete(scope: DeleteScope) {
        val current = mutableState.value
        if (current.busy || current.deleteTrackIds.isEmpty()) {
            return
        }
        val ids = current.deleteTrackIds
        mutableState.update { state -> state.copy(busy = true, error = null) }
        viewModelScope.launch {
            val results = runCatching {
                ids.map { id -> deleteManager.delete(id, scope) }
            }
            val succeeded = results.getOrNull()
                ?.all { result ->
                    result == DeleteResult.Deleted || result == DeleteResult.Missing
                } == true
            mutableState.update { state ->
                if (succeeded) {
                    state.copy(
                        selection = SelectionState(),
                        confirmingDelete = false,
                        deleteTrackIds = emptyList(),
                        deleteTrackCount = 0,
                        deletePlaylistCount = 0,
                        deleteDeviceAvailable = false,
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
