package dev.benyamin.lethe.ui.library

/** Contextual multi-select mode shared by every track list. */
data class SelectionState(
    val active: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
) {
    val count: Int get() = selectedIds.size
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
    val requestDelete: () -> Unit = {},
)
