package dev.benyamin.lethe.ui.library

/** Contextual multi-select mode shared by every track list. */
data class SelectionState(
    val active: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
) {
    val count: Int get() = selectedIds.size
}

/**
 * Adds [ids] when the selection does not already contain all of them, or
 * removes them when it does. Emptying the selection leaves selection mode.
 */
internal fun SelectionState.toggleIds(ids: Set<String>): SelectionState {
    if (ids.isEmpty()) {
        return this
    }
    val remaining = if (selectedIds.containsAll(ids)) {
        selectedIds - ids
    } else {
        selectedIds + ids
    }
    return if (remaining.isEmpty()) {
        SelectionState()
    } else {
        copy(active = true, selectedIds = remaining)
    }
}

/** Screen-level callbacks for entering, changing and acting on a selection. */
data class SelectionActions(
    val enterSelection: (String) -> Unit = {},
    val toggle: (String) -> Unit = {},
    val selectAll: (List<String>) -> Unit = {},
    val clear: () -> Unit = {},
    val editTags: () -> Unit = {},
    val writeTags: () -> Unit = {},
    val addToPlaylist: () -> Unit = {},
    val requestMove: () -> Unit = {},
    val requestDelete: () -> Unit = {},
    val enterFolderSelection: (String) -> Unit = {},
    val toggleFolder: (String) -> Unit = {},
    val selectFolders: (List<String>) -> Unit = {},
)
