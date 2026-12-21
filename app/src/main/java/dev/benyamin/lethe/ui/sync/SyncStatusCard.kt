package dev.benyamin.lethe.ui.sync

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.SyncOutcome
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassField
import dev.benyamin.lethe.ui.theme.glassPanel
import dev.benyamin.lethe.ui.theme.glassTint
import dev.benyamin.lethe.util.FileSize

/**
 * Overview of the configured server: reachability, last sync, device count,
 * storage use, and the open conflict count. The grouped rows below the card
 * are edited in [SyncSetupScreen].
 */
@Composable
fun SyncStatusCard(
    state: SyncSetupUiState,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val defaultServerName = stringResource(R.string.sync_server_default)
    val status = state.status ?: SyncStatus(
        online = false,
        lastSyncAt = null,
        deviceCount = 0,
        storageUsedBytes = 0L,
        quotaBytes = null,
        conflictCount = 0,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sync-status-card")
            .glassPanel(RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .glassTint(RoundedCornerShape(8.dp), showBorder = true),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sync),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        state.authRevoked -> stringResource(R.string.sync_status_token_rejected)
                        state.configured -> stringResource(
                            R.string.sync_status_connected_via,
                            state.serverName.ifBlank { defaultServerName },
                        )
                        else -> stringResource(R.string.sync_status_not_connected)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (!state.configured) {
                        stringResource(R.string.sync_status_not_connected_body)
                    } else if (state.authRevoked) {
                        stringResource(R.string.sync_status_token_rejected_body)
                    } else {
                        metaLine(
                            lastSyncLabel(status.lastSyncAt),
                            pluralStringResource(
                                R.plurals.sync_device_count,
                                status.deviceCount,
                                status.deviceCount,
                            ),
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.testTag("sync-status-subtitle"),
                )
                if (state.configured && !state.authRevoked) {
                    when (state.progress.outcome) {
                        SyncOutcome.Partial -> Text(
                            text = stringResource(R.string.sync_status_last_result_partial),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.warning,
                            modifier = Modifier.testTag("sync-last-result"),
                        )
                        SyncOutcome.Failure -> Text(
                            text = stringResource(R.string.sync_status_last_result_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                            modifier = Modifier.testTag("sync-last-result"),
                        )
                        SyncOutcome.None, SyncOutcome.Success -> Unit
                    }
                }
            }
        }

        if (state.configured) {
            HorizontalDivider(color = colors.outlineSoft)
            if (status.serverTracks > 0 || status.serverPlaylists > 0) {
                Text(
                    text = metaLine(
                        pluralStringResource(
                            R.plurals.sync_server_tracks,
                            status.serverTracks,
                            status.serverTracks,
                        ),
                        pluralStringResource(
                            R.plurals.sync_server_playlists,
                            status.serverPlaylists,
                            status.serverPlaylists,
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.testTag("sync-status-library"),
                )
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                StatusStat(
                    label = stringResource(R.string.sync_status_storage),
                    value = storageLabel(status),
                    modifier = Modifier.weight(1f),
                )
                StatusStat(
                    label = stringResource(R.string.sync_status_conflicts),
                    value = status.conflictCount.toString(),
                    valueColor = if (status.conflictCount > 0) colors.warning else null,
                    modifier = Modifier.weight(1f).testTag("sync-status-conflicts"),
                )
            }
        }
    }
}

@Composable
private fun StatusStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
) {
    val colors = LocalLetheColors.current

    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor ?: colors.onSurface,
        )
    }
}

@Composable
private fun lastSyncLabel(lastSyncAt: Long?): String {
    if (lastSyncAt == null) {
        return stringResource(R.string.sync_status_last_sync_never)
    }
    val now = remember(lastSyncAt) { System.currentTimeMillis() }
    val relative = DateUtils.getRelativeTimeSpanString(
        lastSyncAt,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
    return stringResource(R.string.sync_status_last_sync, relative)
}

@Composable
private fun storageLabel(status: SyncStatus): String {
    val used = FileSize.format(status.storageUsedBytes)
    val quota = status.quotaBytes
    return if (quota != null) {
        stringResource(R.string.sync_status_quota, used, FileSize.format(quota))
    } else {
        used
    }
}

/** Status pill shared by the header, card and URL rows. */
@Composable
fun SyncChip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier
            .glassTint(RoundedCornerShape(6.dp), showBorder = true)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(color, CircleShape),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
    }
}
