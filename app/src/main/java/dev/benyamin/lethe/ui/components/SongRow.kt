package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.letheMenuColor

@Composable
fun SongRow(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onMerge: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onRemoveFromDevice: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onToggleFavourite: (() -> Unit)? = null,
) {
    val colors = LocalLetheColors.current
    var menuOpen by remember { mutableStateOf(false) }
    val statusLabel = when (track.availability) {
        TrackAvailability.Downloaded -> null
        TrackAvailability.Missing -> R.string.library_availability_missing
        TrackAvailability.Excluded -> R.string.library_availability_excluded
    }
    val rowModifier = if (selected != null) {
        modifier.toggleable(
            value = selected,
            role = Role.Checkbox,
            onValueChange = { onClick() },
        )
    } else {
        modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            role = Role.Button,
        )
    }

    Row(
        modifier = rowModifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag("song-row-${track.id}")
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
        }
        if (selected != null) {
            SelectionCheckbox(
                selected = selected,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        Artwork(
            artworkHash = track.artworkHash,
            title = track.title,
            artist = track.artist,
            modifier = Modifier.size(44.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.library_song_meta, track.artist, track.album),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = statusLabel
                ?.let { label -> stringResource(label) }
                ?: formatTime(track.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = if (track.availability == TrackAvailability.Missing) {
                colors.warning
            } else {
                colors.textSecondary
            },
            modifier = Modifier.padding(start = 12.dp),
        )
        if (selected == null && onToggleFavourite != null) {
            IconButton(
                onClick = onToggleFavourite,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("favourite-${track.id}"),
            ) {
                Icon(
                    painter = painterResource(
                        if (track.favourite) {
                            R.drawable.ic_heart_filled
                        } else {
                            R.drawable.ic_heart
                        },
                    ),
                    contentDescription = stringResource(
                        if (track.favourite) {
                            R.string.favourite_remove
                        } else {
                            R.string.favourite_add
                        },
                    ),
                    tint = if (track.favourite) colors.primary else colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
        val removable = track.canExclude && track.availability != TrackAvailability.Excluded
        val downloadable = track.availability == TrackAvailability.Excluded
        if (onMerge != null ||
            onDelete != null ||
            (onRemoveFromDevice != null && removable) ||
            (onDownload != null && downloadable)
        ) {
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("song-more-${track.id}"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more),
                        contentDescription = stringResource(
                            R.string.merge_more,
                            track.title,
                        ),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                        containerColor = letheMenuColor(),
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    if (onMerge != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.merge_menu)) },
                            onClick = {
                                menuOpen = false
                                onMerge()
                            },
                            modifier = Modifier.testTag("song-merge-${track.id}"),
                        )
                    }
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.song_delete),
                                    color = colors.loss,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                            modifier = Modifier.testTag("song-delete-${track.id}"),
                        )
                    }
                    if (onRemoveFromDevice != null && removable) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.song_remove_device)) },
                            onClick = {
                                menuOpen = false
                                onRemoveFromDevice()
                            },
                            modifier = Modifier.testTag("song-remove-${track.id}"),
                        )
                    }
                    if (onDownload != null && downloadable) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.song_download)) },
                            onClick = {
                                menuOpen = false
                                onDownload()
                            },
                            modifier = Modifier.testTag("song-download-${track.id}"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelectionCheckbox(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(4.dp)

    Box(
        modifier = modifier
            .size(20.dp)
            .clip(shape)
            .background(if (selected) colors.primary else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outline,
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
