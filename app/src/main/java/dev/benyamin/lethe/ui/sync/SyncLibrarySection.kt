package dev.benyamin.lethe.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.BlobKind
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.settings.SettingsRow
import dev.benyamin.lethe.ui.settings.SettingsSection
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.util.FileSize

/**
 * One honest breakdown of what the server has, what this library knows, what
 * is stored on disk, and where the gaps come from.
 */
@Composable
fun SyncLibraryStorageSection(
    state: SyncSetupUiState,
    onOpenStorage: () -> Unit,
    onOpenExclusions: () -> Unit,
    onRestoreExclusions: () -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val status = state.status
    val serverTracks = status?.serverTracks ?: 0
    val serverPlaylists = status?.serverPlaylists ?: 0
    val online = status?.online == true
    val missingAudio = state.missing.count { ref -> ref.kind == BlobKind.Audio }
    val missingArtwork = state.missing.count { ref -> ref.kind == BlobKind.Artwork }
    val serverKnown = state.lastCheckedAt != null
    val pendingWork = state.pendingChanges > 0 || state.pendingUploads > 0
    val localOnly = (state.libraryTracks - serverTracks).coerceAtLeast(0)
    val serverOnly = (serverTracks - state.libraryTracks).coerceAtLeast(0)

    SettingsSection(
        title = stringResource(R.string.sync_library_section),
        modifier = modifier.fillMaxWidth().testTag("sync-library-section"),
    ) {
        SettingsRow(
            title = stringResource(R.string.sync_library_server),
            subtitle = if (serverKnown) {
                null
            } else {
                stringResource(R.string.sync_health_checked_never)
            },
            showDivider = false,
            trailing = {
                if (serverKnown) {
                    Text(
                        text = stringResource(
                            R.string.sync_library_server_value,
                            pluralStringResource(
                                R.plurals.sync_server_tracks,
                                serverTracks,
                                serverTracks,
                            ),
                            pluralStringResource(
                                R.plurals.sync_server_playlists,
                                serverPlaylists,
                                serverPlaylists,
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            },
            modifier = Modifier.testTag("sync-library-server"),
        )
        SettingsRow(
            title = stringResource(R.string.sync_library_device),
            subtitle = stringResource(
                R.string.sync_library_device_value,
                state.libraryTracks,
                state.localTracks,
            ),
            modifier = Modifier.testTag("sync-library-device"),
        )
        SettingsRow(
            title = stringResource(R.string.sync_library_excluded),
            subtitle = metaLine(
                pluralStringResource(
                    R.plurals.storage_exclusions_count,
                    state.excludedCount,
                    state.excludedCount,
                ),
                stringResource(R.string.storage_excluded_note),
            ),
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (state.excludedCount > 0) {
                        TextButton(
                            onClick = onRestoreExclusions,
                            modifier = Modifier.testTag("sync-excluded-restore"),
                        ) {
                            Text(stringResource(R.string.sync_library_restore_all))
                        }
                    }
                    TextButton(
                        onClick = onOpenExclusions,
                        modifier = Modifier.testTag("sync-excluded-manage"),
                    ) {
                        Text(stringResource(R.string.sync_network_manage))
                    }
                }
            },
            modifier = Modifier.testTag("sync-library-excluded"),
        )
        SettingsRow(
            title = stringResource(R.string.sync_library_pending_uploads),
            subtitle = if (pendingWork) {
                stringResource(
                    R.string.sync_library_pending_value,
                    state.pendingChanges,
                    state.pendingUploads,
                    FileSize.format(state.pendingUploadBytes),
                )
            } else {
                stringResource(R.string.sync_library_no_pending)
            },
            trailing = {
                if (pendingWork) {
                    TextButton(
                        onClick = onSyncNow,
                        modifier = Modifier.testTag("sync-pending-sync"),
                    ) {
                        Text(stringResource(R.string.sync_sync_now))
                    }
                }
            },
            modifier = Modifier.testTag("sync-library-pending"),
        )
        if (online && localOnly > 0) {
            SettingsRow(
                title = stringResource(R.string.sync_library_local_only),
                subtitle = pluralStringResource(
                    R.plurals.sync_library_local_only_value,
                    localOnly,
                    localOnly,
                ),
                trailing = {
                    TextButton(
                        onClick = onSyncNow,
                        modifier = Modifier.testTag("sync-local-only-sync"),
                    ) {
                        Text(stringResource(R.string.sync_sync_now))
                    }
                },
                modifier = Modifier.testTag("sync-library-local-only"),
            )
        }
        if (serverOnly > 0) {
            SettingsRow(
                title = stringResource(R.string.sync_library_server_only),
                subtitle = pluralStringResource(
                    R.plurals.sync_missing_pull_hint,
                    serverOnly,
                    serverOnly,
                ),
                trailing = {
                    TextButton(
                        onClick = onSyncNow,
                        modifier = Modifier.testTag("sync-server-only-sync"),
                    ) {
                        Text(stringResource(R.string.sync_sync_now))
                    }
                },
                modifier = Modifier.testTag("sync-library-server-only"),
            )
        }
        SettingsRow(
            title = stringResource(R.string.sync_library_missing),
            subtitle = when {
                missingAudio > 0 || missingArtwork > 0 -> stringResource(
                    R.string.sync_library_missing_value,
                    missingAudio,
                    missingArtwork,
                    FileSize.format(state.mirrorStatus.bytesNeeded),
                )
                serverTracks > 0 && serverTracks <= state.localTracks ->
                    stringResource(R.string.sync_missing_empty)
                else -> stringResource(R.string.sync_library_no_missing)
            },
            modifier = Modifier.testTag("sync-library-missing"),
        )
        SettingsRow(
            title = stringResource(R.string.sync_library_storage_local),
            subtitle = if (state.mirrorStatus.lowStorage && state.missing.isNotEmpty()) {
                stringResource(
                    R.string.storage_low_space_note,
                    FileSize.format(state.mirrorStatus.shortfallBytes),
                )
            } else {
                stringResource(
                    R.string.sync_library_storage_local_value,
                    FileSize.format(state.localBytes),
                    FileSize.format(state.mirrorStatus.freeBytes),
                )
            },
            trailing = {
                TextButton(
                    onClick = onOpenStorage,
                    modifier = Modifier.testTag("sync-storage-link"),
                ) {
                    Text(stringResource(R.string.storage_title))
                }
            },
            modifier = Modifier.testTag("sync-local-storage"),
        )
        SettingsRow(
            title = stringResource(R.string.sync_library_storage_server),
            subtitle = when {
                status == null -> stringResource(R.string.sync_health_checked_never)
                status.quotaBytes != null -> stringResource(
                    R.string.storage_server_usage,
                    FileSize.format(status.storageUsedBytes),
                    FileSize.format(status.quotaBytes),
                )
                else -> stringResource(
                    R.string.storage_server_usage_no_quota,
                    FileSize.format(status.storageUsedBytes),
                )
            },
            modifier = Modifier.testTag("sync-server-storage"),
        )
    }
}
