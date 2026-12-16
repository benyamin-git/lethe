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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.backup.RestorePreview
import dev.benyamin.lethe.data.backup.RestoreRejection
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import dev.benyamin.lethe.ui.theme.letheSheetColor
import dev.benyamin.lethe.ui.theme.glassPanel

@Composable
fun DataScreen(
    state: DataUiState,
    actions: DataActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let(actions.export) }
    val restorePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(actions.inspect) }

    state.preview?.let { preview ->
        RestoreDialog(
            preview = preview,
            onConfirm = actions.confirmRestore,
            onCancel = actions.cancelRestore,
        )
    }

    ChromeScreen(
        chrome = { DetailChromeBar(onBack = actions.back) },
        modifier = modifier
            .fillMaxSize()
            .testTag("data-screen"),
    ) { topInset ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            DetailHeaderContent(
                title = stringResource(R.string.data_title),
                modifier = Modifier.padding(top = topInset + 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            Text(
                text = stringResource(R.string.data_body),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textBody,
            )
            Text(
                text = stringResource(R.string.data_warning),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.warning,
                modifier = Modifier.testTag("data-warning"),
            )
            Text(
                text = stringResource(R.string.data_local_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )

            ArchiveCard(
                title = stringResource(R.string.data_backup_title),
                note = stringResource(
                    R.string.data_backup_summary,
                    state.trackCount,
                    state.playlistCount,
                    state.playEventCount,
                ),
                tag = "data-backup",
            ) {
                Button(
                    onClick = { folderPicker.launch(null) },
                    enabled = !state.backup.running,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .testTag("data-backup-choose"),
                ) {
                    Text(stringResource(R.string.data_backup_choose))
                }
                if (state.backup.running) {
                    ArchiveProgress(
                        processed = state.backup.processedArtwork,
                        total = state.backup.totalArtwork,
                        preparing = stringResource(R.string.data_backup_preparing),
                        progress = stringResource(R.string.data_backup_progress),
                        tag = "data-backup-progress",
                    )
                }
                if (state.backup.done) {
                    Text(
                        text = stringResource(
                            R.string.data_backup_result,
                            state.backup.fileName.orEmpty(),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.profit,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .testTag("data-backup-result"),
                    )
                }
                if (state.backup.failed) {
                    Text(
                        text = stringResource(R.string.data_backup_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.loss,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            ArchiveCard(
                title = stringResource(R.string.data_restore_title),
                note = stringResource(R.string.data_restore_body),
                tag = "data-restore",
            ) {
                Button(
                    onClick = {
                        restorePicker.launch(
                            arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "application/octet-stream",
                            ),
                        )
                    },
                    enabled = !state.restore.running && !state.inspecting,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .testTag("data-restore-choose"),
                ) {
                    Text(stringResource(R.string.data_restore_choose))
                }
                if (state.inspecting) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    )
                    Text(
                        text = stringResource(R.string.data_restore_inspecting),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                state.previewRejection?.let { rejection ->
                    Text(
                        text = stringResource(rejection.message()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.loss,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .testTag("data-restore-error"),
                    )
                }
                if (state.restore.running) {
                    ArchiveProgress(
                        processed = state.restore.processedArtwork,
                        total = state.restore.totalArtwork,
                        preparing = stringResource(R.string.data_restore_running),
                        progress = stringResource(R.string.data_restore_progress),
                        tag = "data-restore-progress",
                    )
                }
                if (state.restore.done) {
                    Text(
                        text = stringResource(
                            R.string.data_restore_result,
                            state.restore.tracks,
                            state.restore.playlists,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.profit,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .testTag("data-restore-result"),
                    )
                }
                if (state.restore.failed) {
                    Text(
                        text = stringResource(
                            state.restore.rejection?.message() ?: R.string.data_restore_failed,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.loss,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun RestoreDialog(
    preview: RestorePreview,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
            containerColor = letheSheetColor(),
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.data_restore_confirm_title)) },
        text = {
            Text(
                text = stringResource(
                    R.string.data_restore_confirm_body,
                    preview.manifest.deviceName,
                    formatDate(preview.manifest.exportedAt),
                    preview.tracks,
                    preview.playlists,
                    preview.playEvents,
                ),
                modifier = Modifier.testTag("data-restore-preview"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("data-restore-confirm"),
            ) {
                Text(stringResource(R.string.data_restore_confirm_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("data-restore-cancel"),
            ) {
                Text(stringResource(R.string.data_restore_cancel))
            }
        },
    )
}

@Composable
private fun ArchiveCard(
    title: String,
    note: String,
    tag: String,
    content: @Composable () -> Unit,
) {
    val colors = LocalLetheColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(12.dp))
            .padding(14.dp)
            .testTag(tag),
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
        content()
    }
}

@Composable
private fun ArchiveProgress(
    processed: Int,
    total: Int,
    preparing: String,
    progress: String,
    tag: String,
) {
    val colors = LocalLetheColors.current
    if (total > 0) {
        LinearProgressIndicator(
            progress = { processed.toFloat() / total.toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
    } else {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
    }
    Text(
        text = if (total > 0) progress.format(processed, total) else preparing,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
        modifier = Modifier
            .padding(top = 6.dp)
            .testTag(tag),
    )
}

private fun RestoreRejection.message(): Int = when (this) {
    RestoreRejection.Version -> R.string.data_restore_incompatible
    RestoreRejection.Format -> R.string.data_restore_not_backup
    RestoreRejection.Corrupt -> R.string.data_restore_corrupt
}

private fun formatDate(iso: String): String = runCatching {
    DATE_FORMAT.format(Instant.parse(iso))
}.getOrDefault(iso)

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter
    .ofPattern("yyyy-MM-dd HH:mm")
    .withZone(ZoneId.systemDefault())
