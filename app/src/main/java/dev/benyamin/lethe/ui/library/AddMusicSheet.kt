package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.LetheModalBottomSheet
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMusicSheet(
    state: ImportUiState,
    onChooseFiles: () -> Unit,
    onChooseFolder: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LetheModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier.testTag("add-music-sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_add_music_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("add-music-close"),
                ) {
                    Text(stringResource(R.string.library_add_music_close))
                }
            }

            if (state.importing) {
                ImportProgressContent(state)
            } else {
                state.result?.let { result ->
                    Text(
                        text = pluralStringResource(
                            R.plurals.library_add_music_result,
                            result.imported,
                            result.imported,
                            result.skipped,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.profit,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .testTag("add-music-result"),
                    )
                    if (result.failed.isNotEmpty()) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.library_add_music_failed_count,
                                result.failed.size,
                                result.failed.size,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                if (state.failed) {
                    Text(
                        text = stringResource(R.string.library_add_music_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .testTag("add-music-failed"),
                    )
                }

                HorizontalDivider(
                    color = colors.outlineSoft,
                    thickness = 1.dp,
                    modifier = Modifier.padding(top = 8.dp),
                )
                AddMusicOption(
                    title = stringResource(R.string.library_add_music_files),
                    subtitle = stringResource(R.string.library_add_music_files_note),
                    onClick = onChooseFiles,
                    modifier = Modifier.testTag("add-music-files"),
                )
                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                AddMusicOption(
                    title = stringResource(R.string.library_add_music_folder),
                    subtitle = stringResource(R.string.library_add_music_folder_note),
                    onClick = onChooseFolder,
                    modifier = Modifier.testTag("add-music-folder"),
                )
            }
        }
    }
}

@Composable
private fun ImportProgressContent(state: ImportUiState) {
    val colors = LocalLetheColors.current
    val progress = state.progress

    if (progress != null && progress.total > 0) {
        LinearProgressIndicator(
            progress = { progress.copied.toFloat() / progress.total },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
        Text(
            text = stringResource(
                R.string.library_add_music_progress,
                progress.copied,
                progress.total,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag("add-music-progress"),
        )
    } else {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
        Text(
            text = stringResource(R.string.library_add_music_preparing),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag("add-music-progress"),
        )
    }
}

@Composable
private fun AddMusicOption(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
    }
}
