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
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.theme.LocalLetheColors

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

    ChromeScreen(
        chrome = { DetailChromeBar(onBack = onBack) },
        modifier = modifier
            .fillMaxSize()
            .testTag("library-data-screen"),
    ) { topInset ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            DetailHeaderContent(
                title = stringResource(R.string.library_data_title),
                modifier = Modifier.padding(top = topInset + 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            Text(
                text = stringResource(R.string.library_data_body),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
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
                        color = colors.error,
                    )
                }
            }
            if (state.failed) {
                Text(
                    text = stringResource(R.string.library_data_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                )
            }
        }
    }
    }
}
