package dev.benyamin.lethe.ui.queue

data class QueueActions(
    val select: (String) -> Unit,
    val close: () -> Unit,
    val remove: (String) -> Unit = {},
    val move: (Int, Int) -> Unit = { _, _ -> },
    val clear: () -> Unit = {},
    val saveAsPlaylist: (String, String) -> Unit = { _, _ -> },
    val toggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
)
