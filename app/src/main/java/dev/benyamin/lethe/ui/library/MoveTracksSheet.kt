package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.FolderSummary
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.LetheModalBottomSheet
import dev.benyamin.lethe.ui.components.LetheTextField
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.tags.BulkEditError
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveTracksSheet(
    folders: List<FolderSummary>,
    trackCount: Int,
    busy: Boolean,
    error: BulkEditError?,
    onMove: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var destination by rememberSaveable { mutableStateOf("") }

    LetheModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier.testTag("move-tracks-sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.move_tracks_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.move_tracks_count,
                    trackCount,
                    formatCount(trackCount),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            LetheTextField(
                value = destination,
                onValueChange = { destination = it },
                label = stringResource(R.string.move_folder_field),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("move-folder-field"),
            )
            Text(
                text = stringResource(R.string.move_folder_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            if (folders.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.move_folders_heading),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .testTag("move-folders-list"),
                ) {
                    items(folders, key = { folder -> folder.path }) { folder ->
                        Text(
                            text = folder.path,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { destination = folder.path }
                                .padding(vertical = 12.dp)
                                .testTag("move-folder-${folder.path}"),
                        )
                        HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                    }
                }
            }
            error?.let { current ->
                Text(
                    text = when (current) {
                        BulkEditError.InvalidDestination -> stringResource(
                            R.string.move_error_invalid,
                        )
                        else -> stringResource(R.string.move_error_failed)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                    modifier = Modifier.testTag("move-error"),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("move-cancel"),
                ) {
                    Text(stringResource(R.string.move_cancel))
                }
                Button(
                    onClick = { onMove(destination) },
                    enabled = !busy && destination.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("move-confirm"),
                ) {
                    Text(stringResource(R.string.move_confirm))
                }
            }
        }
    }
}
