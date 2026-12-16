package dev.benyamin.lethe.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.DetailHeader
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.screenBackground

@Composable
fun LibraryDataScreen(
    state: LibraryDataUiState,
    onBack: () -> Unit,
    onFolderPicked: (Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let(onFolderPicked) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .screenBackground()
            .testTag("library-data-screen"),
    ) {
        DetailHeader(
            title = stringResource(R.string.library_data_title),
            onBack = onBack,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.library_data_body),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textBody,
            )
            Text(
                text = stringResource(R.string.library_data_note),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            Button(
                onClick = { folderPicker.launch(null) },
                enabled = state.trackCount > 0 && !state.running,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library-export-choose"),
            ) {
                Text(stringResource(R.string.library_data_choose_folder))
            }
            if (state.trackCount == 0) {
                Text(
                    text = stringResource(R.string.library_data_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            if (state.running) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = if (state.exported == 0) {
                        stringResource(R.string.library_data_preparing)
                    } else {
                        pluralStringResource(
                            R.plurals.library_data_progress,
                            state.exported,
                            state.exported,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            state.summary?.let { summary ->
                Text(
                    text = pluralStringResource(
                        R.plurals.library_data_result,
                        summary.exported,
                        summary.exported,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.profit,
                )
                if (summary.failed > 0) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.library_data_failed_count,
                            summary.failed,
                            summary.failed,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.loss,
                    )
                }
            }
            if (state.failed) {
                Text(
                    text = stringResource(R.string.library_data_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.loss,
                )
            }
        }
    }
}
