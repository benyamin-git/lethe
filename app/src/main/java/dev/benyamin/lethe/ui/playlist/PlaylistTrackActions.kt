package dev.benyamin.lethe.ui.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/**
 * Playlist row in reorder mode: a drag handle on the left and a remove button
 * on the right. Dragging reports vertical deltas so the screen can pick the
 * target index and commit one move when the finger lifts.
 */
@Composable
fun PlaylistTrackEditRow(
    track: Track,
    dragging: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    onDragCancel: () -> Unit = onDragEnd,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
) {
    val colors = LocalLetheColors.current
    val moveUpLabel = stringResource(R.string.playlist_move_up)
    val moveDownLabel = stringResource(R.string.playlist_move_down)
    val dragLabel = stringResource(R.string.playlist_drag_handle, track.title)

    SongRow(
        track = track,
        onClick = {},
        modifier = modifier.background(
            if (dragging) colors.surface3 else Color.Transparent,
        ),
        leading = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .testTag("playlist-drag-${track.id}")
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
                    .pointerInput(track.id) {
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
        },
        trailing = {
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("playlist-remove-${track.id}"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.playlist_remove, track.title),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    )
}
