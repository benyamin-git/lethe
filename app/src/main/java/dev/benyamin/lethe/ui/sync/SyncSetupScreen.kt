package dev.benyamin.lethe.ui.sync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import dev.benyamin.lethe.ui.components.LetheTextField
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.OutlinedButton
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.LetheAlertDialog
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.settings.TransferBlock
import dev.benyamin.lethe.ui.settings.SettingsRow
import dev.benyamin.lethe.ui.settings.SettingsSection
import dev.benyamin.lethe.ui.settings.SettingsValue
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.util.definesPermission
import dev.benyamin.lethe.ui.components.ChromeScreen
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.style.TextOverflow
import dev.benyamin.lethe.ui.theme.glassField
import dev.benyamin.lethe.ui.theme.glassPanel

private enum class SyncDialog { None, ServerName, DeviceName, Token, Url, InsecureHttp }

@Composable
fun SyncSetupScreen(
    state: SyncSetupUiState,
    actions: SyncSetupActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    ChromeScreen(
        chrome = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = actions.back,
                    modifier = Modifier.testTag("detail-back"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_back),
                        contentDescription = stringResource(R.string.detail_back),
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.sync_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                )
                Box(modifier = Modifier.padding(end = 12.dp)) {
                    SyncHeaderChip(state)
                }
            }
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("sync-setup-screen"),
    ) { topInset ->
        SyncServerContent(
            state = state,
            actions = actions,
            topInset = topInset,
        )
    }
}

/** Shared server page body, used by the Library Server tab and onboarding route. */
@Composable
fun SyncServerContent(
    state: SyncSetupUiState,
    actions: SyncSetupActions,
    topInset: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    var dialog by remember { mutableStateOf(SyncDialog.None) }
    var missingExpanded by rememberSaveable { mutableStateOf(false) }
    var missingFilter by rememberSaveable { mutableStateOf(MissingFilter.All) }
    var missingSort by rememberSaveable { mutableStateOf(MissingSort.Default) }
    var missingQuery by rememberSaveable { mutableStateOf("") }
    var connectionExpanded by rememberSaveable { mutableStateOf(!state.configured) }
    val context = LocalContext.current
    var pendingNetworkAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var localNetworkDenied by remember { mutableStateOf(false) }
    val localNetworkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            localNetworkDenied = true
        }
        pendingNetworkAction?.invoke()
        pendingNetworkAction = null
    }

    fun withLocalNetworkAccess(action: () -> Unit) {
        val needsPermission = Build.VERSION.SDK_INT >= 37 &&
            requiresLocalNetworkPermission(
                sdkInt = Build.VERSION.SDK_INT,
                granted = context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) ==
                    PackageManager.PERMISSION_GRANTED,
                defined = context.packageManager.definesPermission(
                    Manifest.permission.ACCESS_LOCAL_NETWORK,
                ),
            )
        if (!needsPermission) {
            action()
            return
        }
        pendingNetworkAction = action
        localNetworkLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    val resolvedActions = actions.copy(
        testConnection = { withLocalNetworkAccess(actions.testConnection) },
        save = { withLocalNetworkAccess(actions.save) },
        syncNow = { withLocalNetworkAccess(actions.syncNow) },
        downloadAll = { withLocalNetworkAccess(actions.downloadAll) },
        downloadRef = { ref -> withLocalNetworkAccess { actions.downloadRef(ref) } },
        refresh = { withLocalNetworkAccess(actions.refresh) },
    )

    if (dialog == SyncDialog.ServerName) {
        SyncNameDialog(
            title = stringResource(R.string.sync_server_rename_title),
            note = stringResource(R.string.sync_server_rename_note),
            initial = state.serverName,
            confirmTag = "sync-server-confirm",
            onConfirm = {
                actions.setServerName(it)
                dialog = SyncDialog.None
            },
            onDismiss = { dialog = SyncDialog.None },
        )
    }
    if (dialog == SyncDialog.DeviceName) {
        SyncNameDialog(
            title = stringResource(R.string.sync_device_rename_title),
            note = stringResource(R.string.sync_device_note),
            initial = state.deviceName,
            confirmTag = "sync-device-confirm",
            onConfirm = {
                actions.setDeviceName(it)
                dialog = SyncDialog.None
            },
            onDismiss = { dialog = SyncDialog.None },
        )
    }
    if (dialog == SyncDialog.Token) {
        TokenDialog(
            onConfirm = {
                actions.setToken(it)
                dialog = SyncDialog.None
            },
            onDismiss = { dialog = SyncDialog.None },
        )
    }
    if (dialog == SyncDialog.Url) {
        ServerUrlEditor(
            onAdd = {
                actions.addUrl(it)
                dialog = SyncDialog.None
            },
            onDismiss = { dialog = SyncDialog.None },
        )
    }
    if (state.pendingInsecureHttp) {
        LetheAlertDialog(
            onDismissRequest = actions.dismissInsecureHttp,
            title = { Text(stringResource(R.string.sync_http_title)) },
            text = { Text(stringResource(R.string.sync_http_body)) },
            confirmButton = {
                TextButton(
                    onClick = actions.confirmInsecureHttp,
                    modifier = Modifier.testTag("sync-http-confirm"),
                ) {
                    Text(
                        text = stringResource(R.string.sync_http_confirm),
                        color = colors.warning,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = actions.dismissInsecureHttp,
                    modifier = Modifier.testTag("sync-http-cancel"),
                ) {
                    Text(stringResource(R.string.sync_cancel))
                }
            },
            modifier = Modifier.testTag("sync-http-dialog"),
        )
    }
    if (localNetworkDenied) {
        LetheAlertDialog(
            onDismissRequest = { localNetworkDenied = false },
            title = { Text(stringResource(R.string.sync_local_network_title)) },
            text = { Text(stringResource(R.string.sync_local_network_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        localNetworkDenied = false
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    },
                    modifier = Modifier.testTag("sync-local-network-settings"),
                ) {
                    Text(stringResource(R.string.sync_open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { localNetworkDenied = false }) {
                    Text(stringResource(R.string.sync_cancel))
                }
            },
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("sync-screen"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 8.dp,
                bottom = 24.dp,
            ),
        ) {
            item(key = "status") {
                SyncStatusCard(
                    state = state,
                    onSyncNow = resolvedActions.syncNow,
                    onRefresh = resolvedActions.refresh,
                    onReplaceToken = {
                        connectionExpanded = true
                        dialog = SyncDialog.Token
                    },
                    onDownloadMissing = resolvedActions.downloadAll,
                )
            }

            if (state.configured && state.hasUnsavedChanges) {
                item(key = "unsaved") {
                    SyncUnsavedChangesBar(
                        onSave = resolvedActions.save,
                        onDiscard = resolvedActions.discardChanges,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            state.error?.let { error ->
                item(key = "error") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 8.dp),
                    ) {
                        Text(
                            text = error.message(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                            modifier = Modifier.testTag("sync-error"),
                        )
                        if (error is SyncSetupError.TransfersBlocked) {
                            TextButton(
                                onClick = actions.openNetwork,
                                modifier = Modifier.testTag("sync-error-network"),
                            ) {
                                Text(stringResource(R.string.sync_open_network))
                            }
                        }
                    }
                }
            }

            if (state.configured && !state.authRevoked && state.conflicts.isNotEmpty()) {
                item(key = "conflicts") {
                    SyncConflictsSection(
                        conflicts = state.conflicts,
                        onReviewAll = actions.openConflicts,
                        onOpen = actions.openConflict,
                    )
                }
            }

            val showActivity = state.progress.running || state.uploads.running ||
                state.downloads.running ||
                state.downloads.filesDone > 0 || state.downloads.filesFailed > 0 ||
                state.downloads.failed.isNotEmpty() || state.uploads.failed.isNotEmpty() ||
                state.uploads.filesFailed > 0
            if (showActivity) {
                item(key = "activity") {
                    SyncActivitySection(
                        state = state,
                        onCancelSync = resolvedActions.cancelSync,
                        onPauseDownloads = resolvedActions.pauseDownloads,
                        onRetryFailedUploads = resolvedActions.syncNow,
                        onRetryFailedDownloads = resolvedActions.downloadAll,
                    )
                }
            }

            if (state.configured || state.libraryTracks > 0) {
                item(key = "library") {
                    SyncLibraryStorageSection(
                        state = state,
                        onOpenStorage = resolvedActions.openStorage,
                        onOpenExclusions = resolvedActions.openExclusions,
                        onRestoreExclusions = resolvedActions.restoreExclusions,
                        onSyncNow = resolvedActions.syncNow,
                    )
                }
            }

            if (state.configured && !state.authRevoked && state.missing.isNotEmpty()) {
                syncMissingItems(
                    state = state,
                    expanded = missingExpanded,
                    filter = missingFilter,
                    sort = missingSort,
                    query = missingQuery,
                    onToggleExpanded = { missingExpanded = !missingExpanded },
                    onFilterChange = { missingFilter = it },
                    onSortChange = { missingSort = it },
                    onQueryChange = { missingQuery = it },
                    onDownloadAll = resolvedActions.downloadAll,
                    onDownloadRef = resolvedActions.downloadRef,
                    onExclude = resolvedActions.excludeTrack,
                    onOpenAlbum = resolvedActions.openAlbum,
                    onOpenStorage = resolvedActions.openStorage,
                )
            }

            item(key = "connection-header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeader(
                        title = stringResource(R.string.sync_connection_section),
                        actionLabel = stringResource(
                            if (connectionExpanded) {
                                R.string.sync_connection_hide
                            } else {
                                R.string.sync_connection_edit
                            },
                        ),
                        actionTag = "sync-connection-toggle",
                        onAction = { connectionExpanded = !connectionExpanded },
                    )
                    if (!connectionExpanded && state.configured) {
                        val activeUrl = state.urls.firstOrNull { entry -> entry.lastWorking }?.url
                            ?: state.urls.firstOrNull()?.url
                        val summary = if (activeUrl != null) {
                            stringResource(
                                R.string.sync_connection_summary,
                                state.serverName.ifBlank {
                                    stringResource(R.string.sync_server_default)
                                },
                                activeUrl,
                            )
                        } else {
                            state.serverName.ifBlank {
                                stringResource(R.string.sync_server_default)
                            }
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(start = 4.dp, top = 4.dp)
                                .testTag("sync-connection-summary"),
                        )
                    }
                }
            }

            if (connectionExpanded) {
                item(key = "server-section") {
                    SettingsSection(
                        title = stringResource(R.string.sync_section_server),
                        titleTopPadding = 8.dp,
                    ) {
                        SettingsRow(
                            title = state.serverName.ifBlank {
                                stringResource(R.string.sync_server_default)
                            },
                            subtitle = stringResource(R.string.sync_server_note),
                            showDivider = false,
                            modifier = Modifier.testTag("sync-server"),
                            trailing = {
                                TextButton(
                                    onClick = { dialog = SyncDialog.ServerName },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("sync-server-rename"),
                                ) {
                                    Text(stringResource(R.string.sync_server_rename))
                                }
                            },
                        )
                        SettingsRow(
                            title = stringResource(R.string.sync_token),
                            subtitle = state.tokenMasked.ifBlank {
                                stringResource(R.string.sync_token_missing)
                            },
                            modifier = Modifier.testTag("sync-token"),
                            trailing = {
                                TextButton(
                                    onClick = { dialog = SyncDialog.Token },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("sync-token-action"),
                                ) {
                                    Text(
                                        stringResource(
                                            if (state.tokenMasked.isBlank()) {
                                                R.string.sync_token_add
                                            } else {
                                                R.string.sync_token_replace
                                            },
                                        ),
                                    )
                                }
                            },
                        )
                        SettingsRow(
                            title = stringResource(R.string.sync_device),
                            subtitle = state.deviceName,
                            modifier = Modifier.testTag("sync-device"),
                            trailing = {
                                TextButton(
                                    onClick = { dialog = SyncDialog.DeviceName },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("sync-device-rename"),
                                ) {
                                    Text(stringResource(R.string.sync_server_rename))
                                }
                            },
                        )
                        SettingsRow(
                            title = stringResource(R.string.sync_network),
                            subtitle = stringResource(R.string.sync_network_note),
                            modifier = Modifier.testTag("sync-network"),
                            interaction = Modifier.clickable(
                                role = Role.Button,
                                onClick = actions.openNetwork,
                            ),
                            trailing = {
                                SettingsValue(stringResource(R.string.sync_network_manage))
                            },
                        )
                    }
                }

                item(key = "urls") {
                    SettingsSection(title = stringResource(R.string.sync_urls)) {
                        Text(
                            text = stringResource(R.string.sync_urls_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                        if (state.urls.isEmpty()) {
                            Text(
                                text = stringResource(R.string.sync_urls_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        } else {
                            state.urls.forEachIndexed { index, entry ->
                                ServerUrlRow(
                                    entry = entry,
                                    index = index,
                                    count = state.urls.size,
                                    onMoveUp = { actions.moveUrlUp(entry.url) },
                                    onMoveDown = { actions.moveUrlDown(entry.url) },
                                    onRemove = { actions.removeUrl(entry.url) },
                                    showDivider = index > 0,
                                )
                            }
                        }
                    }
                }

                item(key = "add-url") {
                    AddUrlRow(
                        onClick = { dialog = SyncDialog.Url },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                if (state.insecureHttp) {
                    item(key = "insecure") {
                        Row(
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SyncChip(
                                text = stringResource(R.string.sync_insecure_chip),
                                color = colors.warning,
                                modifier = Modifier.testTag("sync-insecure-chip"),
                            )
                        }
                    }
                }

                item(key = "actions") {
                    SyncActions(
                        state = state,
                        actions = resolvedActions,
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncUnsavedChangesBar(
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(12.dp))
            .padding(14.dp)
            .testTag("sync-unsaved"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.sync_unsaved_title),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.sync_unsaved_body),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onDiscard,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("sync-unsaved-discard"),
            ) {
                Text(stringResource(R.string.sync_discard))
            }
            Button(
                onClick = onSave,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("sync-unsaved-save"),
            ) {
                Text(stringResource(R.string.sync_save_changes))
            }
        }
    }
}

@Composable
private fun SyncHeaderChip(state: SyncSetupUiState) {
    val colors = LocalLetheColors.current
    val kind = syncStatusKind(
        configured = state.configured,
        authRevoked = state.authRevoked,
        online = state.status?.online == true,
        progress = state.progress,
        pendingChanges = state.pendingChanges,
        downloading = state.downloads.running,
    )
    val (text, color) = when (kind) {
        SyncStatusKind.Reconnect -> stringResource(R.string.sync_status_reconnect) to colors.error
        SyncStatusKind.NotConnected -> stringResource(R.string.sync_status_not_connected) to
            colors.textSecondary
        SyncStatusKind.Syncing -> stringResource(R.string.sync_syncing) to colors.primary
        SyncStatusKind.Synced -> stringResource(R.string.sync_status_synced) to colors.profit
        SyncStatusKind.Online -> stringResource(R.string.sync_status_online) to colors.profit
        SyncStatusKind.Offline -> stringResource(R.string.sync_status_offline) to colors.warning
    }
    SyncChip(
        text = text,
        color = color,
        modifier = Modifier.testTag("sync-header-chip"),
    )
}

@Composable
private fun AddUrlRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .glassField(RoundedCornerShape(12.dp), showBorder = false)
            .drawBehind {
                drawRoundRect(
                    color = colors.outlineVariant,
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(6.dp.toPx(), 4.dp.toPx()),
                        ),
                    ),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("sync-add-url"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_plus),
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.sync_add_url),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
            )
        }
    }
}

@Composable
private fun SyncActions(
    state: SyncSetupUiState,
    actions: SyncSetupActions,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.configured) {
            OutlinedButton(
                onClick = actions.testConnection,
                enabled = !state.testing && !state.busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("sync-test-connection"),
            ) {
                if (state.testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.sync_testing))
                } else {
                    Text(stringResource(R.string.sync_test))
                }
            }
            Button(
                onClick = actions.save,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("sync-save"),
            ) {
                Text(stringResource(R.string.sync_save_changes))
            }
        } else {
            Button(
                onClick = actions.save,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("sync-save"),
            ) {
                Text(stringResource(R.string.sync_save))
            }
            OutlinedButton(
                onClick = actions.testConnection,
                enabled = !state.testing,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("sync-test-connection"),
            ) {
                if (state.testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.sync_testing))
                } else {
                    Text(stringResource(R.string.sync_test))
                }
            }
        }
    }
}

@Composable
private fun SyncNameDialog(
    title: String,
    note: String,
    initial: String,
    confirmTag: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }

    LetheAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalLetheColors.current.textSecondary,
                )
                LetheTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = stringResource(R.string.sync_name_field),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync-name-field"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value) },
                enabled = value.isNotBlank(),
                modifier = Modifier.testTag(confirmTag),
            ) {
                Text(stringResource(R.string.sync_name_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sync_cancel))
            }
        },
    )
}

@Composable
private fun TokenDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf("") }

    LetheAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_token_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.sync_token_dialog_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalLetheColors.current.textSecondary,
                )
                LetheTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = stringResource(R.string.sync_token_field),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync-token-field"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value) },
                enabled = value.isNotBlank(),
                modifier = Modifier.testTag("sync-token-confirm"),
            ) {
                Text(stringResource(R.string.sync_token_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sync_cancel))
            }
        },
        modifier = Modifier.testTag("sync-token-dialog"),
    )
}

@Composable
internal fun SyncSetupError.message(): String = when (this) {
    SyncSetupError.NoServerUrl -> stringResource(R.string.sync_error_no_urls)
    SyncSetupError.InvalidUrl -> stringResource(R.string.sync_error_invalid_url)
    SyncSetupError.TokenRequired -> stringResource(R.string.sync_error_token)
    SyncSetupError.TokenRejected -> stringResource(R.string.sync_error_token_revoked)
    SyncSetupError.Offline -> stringResource(R.string.sync_error_offline)
    SyncSetupError.InvalidResponse -> stringResource(R.string.sync_error_invalid_response)
    is SyncSetupError.Http -> stringResource(R.string.sync_error_http, code)
    is SyncSetupError.Conflicts -> pluralStringResource(
        R.plurals.sync_error_conflicts,
        count,
        count,
    )
    is SyncSetupError.TransfersBlocked -> when (block) {
        TransferBlock.Metered -> stringResource(R.string.sync_error_transfers_metered)
        TransferBlock.Roaming -> stringResource(R.string.sync_error_transfers_roaming)
        TransferBlock.NoNetwork -> stringResource(R.string.sync_error_transfers_offline)
    }
    SyncSetupError.SaveFailed -> stringResource(R.string.sync_error_save)
    SyncSetupError.SyncFailed -> stringResource(R.string.sync_error_sync_failed)
}
