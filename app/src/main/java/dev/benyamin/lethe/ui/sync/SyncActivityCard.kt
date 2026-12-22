package dev.benyamin.lethe.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.ActiveTransfer
import dev.benyamin.lethe.data.sync.BlobKind
import dev.benyamin.lethe.data.sync.TransferActivity
import dev.benyamin.lethe.data.sync.TransferFailure
import dev.benyamin.lethe.ui.components.OutlinedButton
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassPanel
import dev.benyamin.lethe.util.FileSize

/** Live sync/download activity with pause, cancel and retry controls. */
@Composable
fun SyncActivitySection(
    state: SyncSetupUiState,
    onCancelSync: () -> Unit,
    onPauseDownloads: () -> Unit,
    onRetryFailedUploads: () -> Unit,
    onRetryFailedDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = state.progress
    val uploads = state.uploads
    val downloads = state.downloads
    val syncRunning = progress.running || uploads.running
    val downloadsRunning = downloads.running
    val downloadSummary = !downloadsRunning &&
        (downloads.filesDone > 0 || downloads.filesFailed > 0)
    val uploadFailures = uploads.failed.isNotEmpty()
    if (!syncRunning && !downloadsRunning && !downloadSummary && !uploadFailures) {
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        SectionHeader(title = stringResource(R.string.sync_activity_section))
        Column(
            modifier = Modifier.padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (syncRunning) {
                SyncProgressCard(progress = progress, uploads = uploads)
            }
            if (downloadsRunning) {
                SyncDownloadCard(activity = downloads)
            }
            if (downloadSummary) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(12.dp))
                        .padding(14.dp)
                        .testTag("sync-download-summary"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.sync_activity_last_download,
                            downloads.filesDone,
                            downloads.filesFailed,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalLetheColors.current.onSurface,
                    )
                }
            }
            if (uploadFailures) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(12.dp))
                        .padding(14.dp)
                        .testTag("sync-upload-failures"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sync_activity_failed_uploads),
                        style = MaterialTheme.typography.titleSmall,
                        color = LocalLetheColors.current.onSurface,
                    )
                    uploads.failed.take(5).forEach { failure ->
                        TransferFailureRow(failure)
                    }
                }
            }
            if (progress.running || downloadsRunning || uploadFailures || downloads.failed.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (progress.running) {
                        OutlinedButton(
                            onClick = onCancelSync,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sync-cancel-sync"),
                        ) {
                            Text(stringResource(R.string.sync_activity_cancel_sync))
                        }
                    }
                    if (downloadsRunning) {
                        OutlinedButton(
                            onClick = onPauseDownloads,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sync-pause-downloads"),
                        ) {
                            Text(stringResource(R.string.sync_activity_pause_downloads))
                        }
                    }
                    if (uploadFailures) {
                        OutlinedButton(
                            onClick = onRetryFailedUploads,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sync-retry-uploads"),
                        ) {
                            Text(stringResource(R.string.sync_activity_retry_failed))
                        }
                    }
                    if (!downloadsRunning && downloads.failed.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onRetryFailedDownloads,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sync-retry-downloads"),
                        ) {
                            Text(stringResource(R.string.sync_activity_retry_failed))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferFailureRow(
    failure: TransferFailure,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val title = if (failure.kind == BlobKind.Audio) {
        failure.title.ifBlank { stringResource(R.string.sync_transfer_audio) }
    } else {
        stringResource(R.string.sync_transfer_artwork)
    }
    val subtitle = if (failure.kind == BlobKind.Audio) {
        metaLine(failure.artist, failure.album)
    } else {
        metaLine(failure.title, failure.artist, failure.album)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("failed-transfer-${failure.hash.take(8)}"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = failure.error.toSetupError().message(),
            style = MaterialTheme.typography.bodySmall,
            color = colors.error,
        )
    }
}

/** Live mirror downloads with per-file progress. */
@Composable
fun SyncDownloadCard(
    activity: TransferActivity,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val fraction = if (activity.bytesTotal > 0) {
        (activity.bytesDone.toFloat() / activity.bytesTotal).coerceIn(0f, 1f)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(12.dp))
            .padding(14.dp)
            .testTag("sync-download-progress"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_download),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.sync_download_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (fraction != null) {
                Text(
                    text = stringResource(
                        R.string.sync_transfer_percent,
                        (fraction * 100).toInt(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
            }
        }
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = colors.primary,
                trackColor = colors.surface3,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = colors.primary,
                trackColor = colors.surface3,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = pluralStringResource(
                    R.plurals.sync_progress_files,
                    activity.filesTotal,
                    activity.filesDone,
                    activity.filesTotal,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            if (activity.filesFailed > 0) {
                Text(
                    text = stringResource(R.string.sync_transfer_failed, activity.filesFailed),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }
        }
        if (activity.bytesTotal > 0) {
            Text(
                text = stringResource(
                    R.string.transfer_progress,
                    FileSize.format(activity.bytesDone),
                    FileSize.format(activity.bytesTotal),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        if (activity.active.isNotEmpty()) {
            HorizontalDivider(color = colors.outlineSoft)
            activity.active.forEach { transfer ->
                TransferProgressRow(transfer)
            }
        }
    }
}

/** One in-flight upload or download, with its own progress bar. */
@Composable
internal fun TransferProgressRow(
    transfer: ActiveTransfer,
    modifier: Modifier = Modifier,
    uploading: Boolean = false,
) {
    val colors = LocalLetheColors.current
    val fraction = if (transfer.bytesTotal > 0) {
        (transfer.bytesDone.toFloat() / transfer.bytesTotal).coerceIn(0f, 1f)
    } else {
        null
    }
    val title = if (transfer.kind == BlobKind.Audio) {
        transfer.title.ifBlank { stringResource(R.string.sync_transfer_audio) }
    } else {
        stringResource(R.string.sync_transfer_artwork)
    }
    val subtitle = if (transfer.kind == BlobKind.Audio) {
        metaLine(transfer.artist, transfer.album)
    } else {
        metaLine(transfer.title, transfer.artist, transfer.album)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("active-transfer-${transfer.hash.take(8)}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(
                    if (uploading) R.drawable.ic_upload else R.drawable.ic_download,
                ),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = if (fraction != null) {
                    stringResource(R.string.sync_transfer_percent, (fraction * 100).toInt())
                } else {
                    stringResource(R.string.sync_transfer_starting)
                },
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
        }
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = colors.primary,
                trackColor = colors.surface3,
            )
            Text(
                text = stringResource(
                    R.string.transfer_progress,
                    FileSize.format(transfer.bytesDone),
                    FileSize.format(transfer.bytesTotal),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = colors.primary,
                trackColor = colors.surface3,
            )
        }
    }
}
