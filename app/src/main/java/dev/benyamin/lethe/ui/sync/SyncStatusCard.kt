package dev.benyamin.lethe.ui.sync

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.OutlinedButton
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassPanel
import dev.benyamin.lethe.ui.theme.glassTint
import dev.benyamin.lethe.util.FileSize
import kotlinx.coroutines.delay

/**
 * Overview of the configured server: reachability, last sync, active URL,
 * last check, storage use and the open conflict count. The grouped rows below
 * the card are edited in [SyncSetupScreen].
 */
@Composable
fun SyncStatusCard(
    state: SyncSetupUiState,
    onSyncNow: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onReplaceToken: () -> Unit = {},
    onDownloadMissing: () -> Unit = {},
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
    val now = rememberNow()
    val activeUrl = state.urls.firstOrNull { entry -> entry.lastWorking }?.url
        ?: state.urls.firstOrNull()?.url
    val primaryLabel = when {
        state.authRevoked -> R.string.sync_health_replace_token
        !state.configured -> null
        status.online != true -> R.string.sync_health_retry
        state.missing.isNotEmpty() && state.pendingChanges == 0 &&
            status.serverTracks <= state.libraryTracks -> R.string.sync_health_download_missing
        else -> R.string.sync_sync_now
    }
    val primaryAction: () -> Unit = when {
        state.authRevoked -> onReplaceToken
        status.online != true -> onRefresh
        state.missing.isNotEmpty() && state.pendingChanges == 0 &&
            status.serverTracks <= state.libraryTracks -> onDownloadMissing
        else -> onSyncNow
    }
    val primaryEnabled = when {
        state.authRevoked -> true
        primaryLabel == R.string.sync_health_retry -> !state.refreshing
        else -> !state.busy && !state.downloads.running && !state.refreshing
    }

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
                            lastSyncLabel(status.lastSyncAt, now),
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
                if (state.configured && activeUrl != null) {
                    Text(
                        text = stringResource(R.string.sync_health_using_url, activeUrl),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("sync-active-url"),
                    )
                }
                if (state.configured) {
                    Text(
                        text = lastCheckedLabel(state.lastCheckedAt, now),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.testTag("sync-last-checked"),
                    )
                }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (primaryLabel != null) {
                    val label = primaryLabel
                    Button(
                        onClick = primaryAction,
                        enabled = primaryEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag(
                                if (label == R.string.sync_sync_now) {
                                    "sync-sync-now"
                                } else {
                                    "sync-health-action"
                                },
                            ),
                    ) {
                        Text(stringResource(label))
                    }
                }
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !state.refreshing,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("sync-refresh"),
                ) {
                    Text(
                        stringResource(
                            if (state.refreshing) {
                                R.string.sync_health_refreshing
                            } else {
                                R.string.sync_health_refresh
                            },
                        ),
                    )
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
private fun rememberNow(): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            now = System.currentTimeMillis()
        }
    }
    return now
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
private fun lastSyncLabel(lastSyncAt: Long?, now: Long): String {
    if (lastSyncAt == null) {
        return stringResource(R.string.sync_status_last_sync_never)
    }
    val relative = DateUtils.getRelativeTimeSpanString(
        lastSyncAt,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
    return stringResource(R.string.sync_status_last_sync, relative)
}

@Composable
private fun lastCheckedLabel(lastCheckedAt: Long?, now: Long): String {
    if (lastCheckedAt == null) {
        return stringResource(R.string.sync_health_checked_never)
    }
    val relative = DateUtils.getRelativeTimeSpanString(
        lastCheckedAt,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
    return stringResource(R.string.sync_health_last_checked, relative)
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
