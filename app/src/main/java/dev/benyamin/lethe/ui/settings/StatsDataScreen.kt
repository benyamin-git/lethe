package dev.benyamin.lethe.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import dev.benyamin.lethe.ui.theme.glassPanel

@Composable
fun StatsDataScreen(
    state: StatsDataUiState,
    onBack: () -> Unit,
    onFolderPicked: (StatsExportFormat, Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    var pendingFormat by remember { mutableStateOf<StatsExportFormat?>(null) }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        val format = pendingFormat
        pendingFormat = null
        if (uri != null && format != null) {
            onFolderPicked(format, uri)
        }
    }
    fun choose(format: StatsExportFormat) {
        pendingFormat = format
        folderPicker.launch(null)
    }

    ChromeScreen(
        chrome = { DetailChromeBar(onBack = onBack) },
        modifier = modifier
            .fillMaxSize()
            .testTag("stats-data-screen"),
    ) { topInset ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            DetailHeaderContent(
                title = stringResource(R.string.stats_data_title),
                modifier = Modifier.padding(top = topInset + 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            Text(
                text = stringResource(R.string.stats_data_body),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.stats_data_note),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            StatsExportCard(
                title = stringResource(R.string.stats_data_json_title),
                note = stringResource(R.string.stats_data_json_note),
                job = state.json,
                enabled = state.eventCount > 0,
                tag = "stats-export-json",
                result = { count ->
                    pluralStringResource(R.plurals.stats_data_json_result, count, count)
                },
                onChoose = { choose(StatsExportFormat.Json) },
            )
            StatsExportCard(
                title = stringResource(R.string.stats_data_csv_title),
                note = stringResource(R.string.stats_data_csv_note),
                job = state.csv,
                enabled = state.eventCount > 0,
                tag = "stats-export-csv",
                result = { count ->
                    pluralStringResource(R.plurals.stats_data_csv_result, count, count)
                },
                onChoose = { choose(StatsExportFormat.Csv) },
            )
            if (state.eventCount == 0) {
                Text(
                    text = stringResource(R.string.stats_data_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
        }
    }
    }
}

@Composable
private fun StatsExportCard(
    title: String,
    note: String,
    job: StatsExportJobState,
    enabled: Boolean,
    tag: String,
    result: @Composable (Int) -> String,
    onChoose: () -> Unit,
) {
    val colors = LocalLetheColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
        Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
        Button(
            onClick = onChoose,
            enabled = enabled && !job.running,
            modifier = Modifier
                .padding(top = 12.dp)
                .testTag("$tag-choose"),
        ) {
            Text(stringResource(R.string.stats_data_choose_folder))
        }
        if (job.running) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            )
            Text(
                text = if (job.exported == 0) {
                    stringResource(R.string.stats_data_preparing)
                } else {
                    stringResource(R.string.stats_data_exporting, job.exported)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (job.finished) {
            Text(
                text = result(job.exported),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.profit,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .testTag("$tag-result"),
            )
        }
        if (job.failed) {
            Text(
                text = stringResource(R.string.stats_data_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
