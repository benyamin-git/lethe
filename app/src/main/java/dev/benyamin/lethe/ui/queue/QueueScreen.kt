package dev.benyamin.lethe.ui.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.formatTime
import dev.benyamin.lethe.ui.playlist.PlaylistEditSheet
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun QueueScreen(
    state: QueueUiState,
    actions: QueueActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val current = state.items.firstOrNull { it.isCurrent }
    var menuOpen by remember { mutableStateOf(false) }
    var showSaveSheet by rememberSaveable { mutableStateOf(false) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var draggingItemId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(LocalDensity.current) { 56.dp.toPx() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("queue-screen"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.queue_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = 56.dp)
                    .semantics { heading() },
            )
            IconButton(
                onClick = actions.close,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 4.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.queue_back),
                    tint = colors.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp),
            ) {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("queue-more"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more),
                        contentDescription = stringResource(R.string.queue_more),
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.queue_save_as_playlist)) },
                        onClick = {
                            menuOpen = false
                            showSaveSheet = true
                        },
                        enabled = state.items.isNotEmpty(),
                        modifier = Modifier.testTag("queue-menu-save"),
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.queue_clear),
                                color = colors.loss,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            showClearDialog = true
                        },
                        enabled = state.items.isNotEmpty(),
                        modifier = Modifier.testTag("queue-menu-clear"),
                    )
                }
            }
        }
        HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (current != null) {
                CurrentTrackPanel(
                    item = current,
                    isPlaying = state.isPlaying,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.queue_next_up).uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, colors.outlineVariant, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = state.items.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                    }
                    Box(modifier = Modifier.weight(1f))
                    if (state.items.isNotEmpty()) {
                        TextButton(
                            onClick = { showSaveSheet = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("queue-save"),
                        ) {
                            Text(
                                text = stringResource(R.string.queue_save_as_playlist)
                                    .uppercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                            )
                        }
                    }
                }

                if (state.items.isEmpty()) {
                    Text(
                        text = stringResource(R.string.queue_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.queue_drag_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.testTag("queue-drag-hint"),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, colors.outlineVariant, RoundedCornerShape(12.dp))
                            .background(colors.surface2),
                    ) {
                        state.items.forEachIndexed { index, item ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = colors.outlineSoft,
                                    thickness = 1.dp,
                                )
                            }
                            val dragging = draggingItemId == item.itemId
                            QueueRow(
                                item = item,
                                dragging = dragging,
                                dragOffset = if (dragging) dragOffset else 0f,
                                onClick = { actions.select(item.itemId) },
                                onDragStart = {
                                    draggingItemId = item.itemId
                                    dragOffset = 0f
                                },
                                onDrag = { delta -> dragOffset += delta },
                                onDragEnd = {
                                    val target = (
                                        index + (dragOffset / rowHeightPx).roundToInt()
                                        ).coerceIn(0, state.items.lastIndex)
                                    draggingItemId = null
                                    dragOffset = 0f
                                    if (target != index) {
                                        actions.move(index, target)
                                    }
                                },
                                onDragCancel = {
                                    draggingItemId = null
                                    dragOffset = 0f
                                },
                                onToggleFavourite = { favourite ->
                                    actions.toggleFavourite(item.track.id, favourite)
                                },
                                onRemove = { actions.remove(item.itemId) },
                                onMoveUp = if (index > 0) {
                                    { actions.move(index, index - 1) }
                                } else {
                                    null
                                },
                                onMoveDown = if (index < state.items.lastIndex) {
                                    { actions.move(index, index + 1) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    TextButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("queue-clear"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = null,
                            tint = colors.loss,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.queue_clear),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.loss,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }

    if (showSaveSheet) {
        PlaylistEditSheet(
            title = stringResource(R.string.queue_save_title),
            initialName = "",
            initialDescription = "",
            onSave = { name, description ->
                showSaveSheet = false
                actions.saveAsPlaylist(name, description)
            },
            onDismiss = { showSaveSheet = false },
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.queue_clear_title)) },
            text = { Text(stringResource(R.string.queue_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        actions.clear()
                    },
                    modifier = Modifier.testTag("queue-clear-confirm"),
                ) {
                    Text(
                        text = stringResource(R.string.queue_clear_confirm),
                        color = colors.loss,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearDialog = false },
                    modifier = Modifier.testTag("queue-clear-cancel"),
                ) {
                    Text(stringResource(R.string.queue_clear_cancel))
                }
            },
            modifier = Modifier.testTag("queue-clear-dialog"),
        )
    }
}

@Composable
private fun CurrentTrackPanel(
    item: QueueItemUi,
    isPlaying: Boolean,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.primarySurface)
            .border(1.dp, colors.primaryLine, shape)
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.queue_now_playing).uppercase(Locale.ROOT),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
            )
            Text(
                text = item.track.title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("queue-now-playing-title"),
            )
            Text(
                text = stringResource(
                    R.string.now_playing_byline,
                    item.track.artist,
                    item.track.album,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, colors.primaryLine, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(colors.primary, RoundedCornerShape(999.dp)),
            )
            Text(
                text = stringResource(
                    if (isPlaying) R.string.queue_playing else R.string.queue_paused,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItemUi,
    dragging: Boolean,
    dragOffset: Float,
    onClick: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onToggleFavourite: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
) {
    val colors = LocalLetheColors.current
    val titleColor = if (item.isCurrent) colors.primary else colors.onSurface
    val dragLabel = stringResource(R.string.queue_drag_handle, item.track.title)
    val removeLabel = stringResource(R.string.queue_remove, item.track.title)
    val moveUpLabel = stringResource(R.string.playlist_move_up)
    val moveDownLabel = stringResource(R.string.playlist_move_down)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = dragOffset }
            .background(
                when {
                    dragging -> colors.surface3
                    item.isCurrent -> colors.primarySurface
                    else -> colors.surface2
                },
            )
            .selectable(
                selected = item.isCurrent,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("queue-item-${item.itemId}")
            .padding(start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .testTag("queue-drag-${item.itemId}")
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .semantics {
                    contentDescription = dragLabel
                    customActions = buildList {
                        if (onMoveUp != null) {
                            add(
                                CustomAccessibilityAction(moveUpLabel) {
                                    onMoveUp()
                                    true
                                },
                            )
                        }
                        if (onMoveDown != null) {
                            add(
                                CustomAccessibilityAction(moveDownLabel) {
                                    onMoveDown()
                                    true
                                },
                            )
                        }
                    }
                }
                .pointerInput(item.itemId) {
                    detectDragGestures(
                        onDragStart = { onDragStart() },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                        onDrag = { change, amount ->
                            change.consume()
                            onDrag(amount.y)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_drag),
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }

        Artwork(
            artworkHash = item.track.artworkHash,
            title = item.track.title,
            artist = item.track.artist,
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.isCurrent) {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(6.dp)
                            .background(colors.primary, RoundedCornerShape(999.dp)),
                    )
                }
                Text(
                    text = item.track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(
                    R.string.now_playing_byline,
                    item.track.artist,
                    item.track.album,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatTime(item.track.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        IconButton(
            onClick = { onToggleFavourite(!item.track.favourite) },
            modifier = Modifier
                .size(48.dp)
                .testTag("favourite-${item.track.id}"),
        ) {
            Icon(
                painter = painterResource(
                    if (item.track.favourite) {
                        R.drawable.ic_heart_filled
                    } else {
                        R.drawable.ic_heart
                    },
                ),
                contentDescription = stringResource(
                    if (item.track.favourite) {
                        R.string.favourite_remove
                    } else {
                        R.string.favourite_add
                    },
                ),
                tint = if (item.track.favourite) colors.primary else colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier
                .size(48.dp)
                .testTag("queue-remove-${item.itemId}"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = removeLabel,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
