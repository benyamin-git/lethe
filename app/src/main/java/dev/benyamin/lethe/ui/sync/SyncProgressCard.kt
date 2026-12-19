package dev.benyamin.lethe.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.SyncPhase
import dev.benyamin.lethe.data.sync.SyncProgress
import dev.benyamin.lethe.data.sync.TransferActivity
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassPanel
import dev.benyamin.lethe.util.FileSize

/** Live sync progress, shown on Home and in the Sync screen. */
@Composable
fun SyncProgressCard(
    progress: SyncProgress,
    modifier: Modifier = Modifier,
    uploads: TransferActivity = TransferActivity(),
) {
    val colors = LocalLetheColors.current
    val fraction = if (progress.bytesTotal > 0) {
        (progress.bytesDone.toFloat() / progress.bytesTotal).coerceIn(0f, 1f)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(12.dp))
            .padding(14.dp)
            .testTag("sync-progress"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_sync),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.sync_notification_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (fraction != null) {
                Text(
                    text = "${(fraction * 100).toInt()}%",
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
                text = stringResource(progress.phase.labelRes()),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            if (progress.filesTotal > 0) {
                Text(
                    text = pluralStringResource(
                        R.plurals.sync_progress_files,
                        progress.filesTotal,
                        progress.filesDone,
                        progress.filesTotal,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        if (progress.bytesTotal > 0) {
            Text(
                text = stringResource(
                    R.string.transfer_progress,
                    FileSize.format(progress.bytesDone),
                    FileSize.format(progress.bytesTotal),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        if (uploads.active.isNotEmpty()) {
            HorizontalDivider(color = colors.outlineSoft)
            uploads.active.forEach { transfer ->
                TransferProgressRow(transfer, uploading = true)
            }
        }
    }
}

internal fun SyncPhase.labelRes(): Int = when (this) {
    SyncPhase.Idle, SyncPhase.Pulling -> R.string.sync_phase_pulling
    SyncPhase.Uploading -> R.string.sync_phase_uploading
    SyncPhase.Pushing -> R.string.sync_phase_pushing
    SyncPhase.Finished -> R.string.sync_phase_finishing
}
