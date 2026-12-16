package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.MergeSide
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.ui.components.formatTime
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.util.FileSize
import dev.benyamin.lethe.ui.theme.letheSheetColor
import dev.benyamin.lethe.ui.theme.glassSub
import dev.benyamin.lethe.ui.theme.letheTextFieldColors

/**
 * Duplicate-track merge flow: search for the second copy, review both sides,
 * choose which one supplies metadata and audio, then confirm by name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeSheet(
    state: MergeUiState,
    actions: MergeActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val survivor = state.survivor

    ModalBottomSheet(
        onDismissRequest = actions.dismiss,
        sheetState = sheetState,
        containerColor = letheSheetColor(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier.testTag("merge-sheet"),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .testTag("merge-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.merge_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = actions.dismiss,
                        modifier = Modifier.testTag("merge-close"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.merge_cancel),
                            tint = colors.onSurface,
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.merge_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textBody,
                )
            }

            if (survivor != null) {
                item {
                    MergeTrackCard(
                        track = survivor,
                        label = stringResource(R.string.merge_keep),
                        modifier = Modifier.testTag("merge-survivor-card"),
                    )
                }
            }

            if (state.loser == null) {
                item {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = actions.setQuery,
                        label = { Text(stringResource(R.string.merge_search)) },
                        singleLine = true,
                        colors = letheTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("merge-search"),
                    )
                }
                if (state.searching) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                }
                if (state.results.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.merge_matches),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                    }
                    items(state.results, key = { track -> track.id }) { track ->
                        TrackPickRow(
                            track = track,
                            onClick = { actions.choose(track.id) },
                        )
                    }
                } else if (
                    state.query.isNotBlank() &&
                    !state.searching
                ) {
                    item {
                        Text(
                            text = stringResource(R.string.merge_no_results),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.testTag("merge-no-results"),
                        )
                    }
                }
            } else {
                item {
                    MergeTrackCard(
                        track = state.loser,
                        label = stringResource(R.string.merge_remove),
                        danger = true,
                        modifier = Modifier.testTag("merge-loser-card"),
                    )
                }
                item {
                    MergeSideSection(
                        title = stringResource(R.string.merge_metadata),
                        survivor = survivor,
                        loser = state.loser,
                        selected = state.keepMetadataFrom,
                        onChoose = actions.setMetadataSide,
                        testPrefix = "merge-metadata",
                        survivorLabel = survivor?.let { track ->
                            sideLabel(track.title, track.artist)
                        }.orEmpty(),
                        loserLabel = sideLabel(state.loser.title, state.loser.artist),
                    )
                }
                item {
                    MergeSideSection(
                        title = stringResource(R.string.merge_audio),
                        survivor = survivor,
                        loser = state.loser,
                        selected = state.keepBlobFrom,
                        onChoose = actions.setAudioSide,
                        testPrefix = "merge-audio",
                        survivorLabel = survivor?.let { track -> audioLabel(track) }.orEmpty(),
                        loserLabel = audioLabel(state.loser),
                    )
                }
                item {
                    Text(
                        text = stringResource(
                            R.string.merge_warning,
                            state.loser.title,
                            survivor?.title.orEmpty(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.warning,
                        modifier = Modifier.testTag("merge-warning"),
                    )
                }
                item {
                    Button(
                        onClick = actions.requestConfirm,
                        enabled = !state.busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("merge-confirm"),
                    ) {
                        if (state.busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = stringResource(R.string.merge_action, state.loser.title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item {
                    OutlinedButton(
                        onClick = actions.backToPicker,
                        enabled = !state.busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("merge-back"),
                    ) {
                        Text(stringResource(R.string.merge_choose_another))
                    }
                }
            }

            state.error?.let { error ->
                item {
                    Text(
                        text = error.message(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.loss,
                        modifier = Modifier.testTag("merge-error"),
                    )
                }
            }
        }
    }

    val loser = state.loser
    if (state.confirming && loser != null && survivor != null) {
        AlertDialog(
            containerColor = letheSheetColor(),
            onDismissRequest = actions.cancelConfirm,
            title = { Text(stringResource(R.string.merge_confirm_title, loser.title)) },
            text = { Text(stringResource(R.string.merge_confirm_body, survivor.title)) },
            confirmButton = {
                TextButton(
                    onClick = actions.confirm,
                    modifier = Modifier.testTag("merge-confirm-dialog"),
                ) {
                    Text(
                        text = stringResource(R.string.merge_confirm_action),
                        color = colors.loss,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = actions.cancelConfirm,
                    modifier = Modifier.testTag("merge-cancel"),
                ) {
                    Text(stringResource(R.string.merge_cancel))
                }
            },
        )
    }
}

@Composable
private fun MergeTrackCard(
    track: Track,
    label: String,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
) {
    val colors = LocalLetheColors.current
    ListPanel(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = if (danger) colors.loss else colors.textSecondary,
            )
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${track.artist} · ${track.album}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = audioLabel(track),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun TrackPickRow(
    track: Track,
    onClick: () -> Unit,
) {
    val colors = LocalLetheColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("merge-result-${track.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${track.artist} · ${track.album}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = audioLabel(track),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun MergeSideSection(
    title: String,
    survivor: Track?,
    loser: Track,
    selected: MergeSide,
    onChoose: (MergeSide) -> Unit,
    testPrefix: String,
    survivorLabel: String,
    loserLabel: String,
) {
    val colors = LocalLetheColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        MergeSideRow(
            label = stringResource(R.string.merge_side_survivor),
            value = survivorLabel,
            selected = selected == MergeSide.Survivor,
            enabled = survivor != null,
            onClick = { onChoose(MergeSide.Survivor) },
            modifier = Modifier.testTag("$testPrefix-survivor"),
        )
        MergeSideRow(
            label = stringResource(R.string.merge_side_loser),
            value = loserLabel,
            selected = selected == MergeSide.Loser,
            enabled = true,
            onClick = { onChoose(MergeSide.Loser) },
            modifier = Modifier.testTag("$testPrefix-loser"),
        )
    }
}

@Composable
private fun MergeSideRow(
    label: String,
    value: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.primarySurface else colors.surface1)
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineVariant,
                shape = RoundedCornerShape(10.dp),
            )
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .border(
                    width = 1.5.dp,
                    color = if (selected) colors.primary else colors.outlineVariant,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(colors.primary, CircleShape),
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) colors.onSurface else colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun sideLabel(title: String, artist: String): String = "$title — $artist"

private fun audioLabel(track: Track): String =
    "${track.format.wireValue.uppercase()} · ${FileSize.format(track.fileSize)} · " +
        formatTime(track.durationMs)

@Composable
private fun MergeError.message(): String = stringResource(
    when (this) {
        MergeError.Missing -> R.string.merge_error_missing
        MergeError.NotSynced -> R.string.merge_error_not_synced
        MergeError.Conflict -> R.string.merge_error_conflict
        MergeError.Offline -> R.string.merge_error_offline
        MergeError.TokenRejected -> R.string.merge_error_token
        MergeError.Server -> R.string.merge_error_server
        MergeError.Unknown -> R.string.merge_error_unknown
    },
)
