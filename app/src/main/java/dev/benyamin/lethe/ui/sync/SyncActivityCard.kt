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
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassPanel
import dev.benyamin.lethe.util.FileSize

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
