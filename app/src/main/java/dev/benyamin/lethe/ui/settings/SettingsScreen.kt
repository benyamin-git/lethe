package dev.benyamin.lethe.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.GlassChromeStack
import dev.benyamin.lethe.ui.theme.glassTint
import dev.benyamin.lethe.ui.theme.hazeContentSource
import dev.benyamin.lethe.ui.theme.screenBackground
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.util.FileSize
import dev.benyamin.lethe.util.definesPermission
import java.io.File
import dev.benyamin.lethe.ui.theme.letheSheetColor

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
    exportedLogs: File? = null,
    onLogsShareHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val colors = LocalLetheColors.current
    var confirmLogExport by remember { mutableStateOf(false) }

    LaunchedEffect(exportedLogs) {
        if (exportedLogs != null) {
            shareLogs(context, exportedLogs)
            onLogsShareHandled()
        }
    }

    if (confirmLogExport) {
        AlertDialog(
            containerColor = letheSheetColor(),
            onDismissRequest = { confirmLogExport = false },
            title = { Text(stringResource(R.string.settings_export_logs_confirm_title)) },
            text = { Text(stringResource(R.string.settings_export_logs_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLogExport = false
                        actions.exportDebugLogs()
                    },
                    modifier = Modifier.testTag("settings-export-confirm"),
                ) {
                    Text(stringResource(R.string.settings_export_logs_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmLogExport = false },
                    modifier = Modifier.testTag("settings-export-cancel"),
                ) {
                    Text(stringResource(R.string.settings_export_logs_cancel))
                }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground(),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .hazeContentSource()
                .testTag("settings-screen"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 56.dp,
                bottom = 24.dp,
            ),
        ) {
            item {
                AppearanceInfoAndThemes(
                    theme = state.theme,
                    accent = state.accent,
                    onTheme = actions.setTheme,
                )
            }

            item {
                AppearanceAccentPanel(
                    theme = state.theme,
                    accent = state.accent,
                    onAccent = actions.setAccent,
                )
            }

            item {
                AppearanceFontPanel(
                    fontMode = state.font,
                    onFont = actions.setFont,
                )
            }

            item {
                AppearanceGlassPanel(
                    enabled = state.glass,
                    onGlass = actions.setGlass,
                )
            }

            item {
                SettingsSection(
                    title = stringResource(R.string.settings_section_library),
                    titleTopPadding = 4.dp,
                ) {
                    SettingsRow(
                        title = stringResource(R.string.settings_library_size),
                        subtitle = stringResource(R.string.settings_library_size_note),
                        showDivider = false,
                        modifier = Modifier.testTag("settings-library-size"),
                        trailing = { SettingsValue(FileSize.format(state.librarySize)) },
                    )
                    SettingsRow(
                        title = if (state.storage.lowStorage) {
                            stringResource(R.string.settings_storage_low)
                        } else {
                            stringResource(R.string.settings_storage)
                        },
                        subtitle = if (state.storage.lowStorage) {
                            stringResource(
                                R.string.settings_storage_low_note,
                                FileSize.format(state.storage.shortfallBytes),
                            )
                        } else {
                            stringResource(
                                R.string.settings_storage_free,
                                FileSize.format(state.storage.freeBytes),
                            )
                        },
                        modifier = Modifier
                            .testTag(
                                if (state.storage.lowStorage) {
                                    "settings-storage-warning"
                                } else {
                                    "settings-storage"
                                },
                            )
                            .clickable(role = Role.Button, onClick = actions.openStorage),
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_exclusions),
                        subtitle = pluralStringResource(
                            R.plurals.settings_exclusions_count,
                            state.exclusionCount,
                            state.exclusionCount,
                        ),
                        modifier = Modifier.testTag("settings-exclusions"),
                        interaction = Modifier.clickable(
                            role = Role.Button,
                            onClick = actions.openExclusions,
                        ),
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_rescan_library),
                        subtitle = rescanSubtitle(state),
                        modifier = Modifier.testTag("settings-rescan-library"),
                        interaction = Modifier.clickable(
                            enabled = !state.rescanRunning,
                            role = Role.Button,
                            onClick = actions.rescanLibrary,
                        ),
                        trailing = {
                            if (state.rescanRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        },
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_export_library),
                        subtitle = stringResource(R.string.settings_export_library_note),
                        modifier = Modifier.testTag("settings-export-library"),
                        interaction = Modifier.clickable(
                            role = Role.Button,
                            onClick = actions.openLibraryData,
                        ),
                    )
                }
            }

            item {
                SettingsSection(
                    title = stringResource(R.string.settings_section_playback),
                    titleTopPadding = 4.dp,
                ) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_pause_headphones),
                        subtitle = stringResource(R.string.settings_pause_headphones_note),
                        checked = state.playback.pauseOnHeadphoneDisconnect,
                        onCheckedChange = actions.setPauseOnHeadphoneDisconnect,
                        showDivider = false,
                        modifier = Modifier.testTag("settings-pause-headphones"),
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_keep_screen_on),
                        subtitle = stringResource(R.string.settings_keep_screen_on_note),
                        checked = state.playback.keepScreenOnInNowPlaying,
                        onCheckedChange = actions.setKeepScreenOnInNowPlaying,
                        modifier = Modifier.testTag("settings-keep-screen-on"),
                    )
                }
            }

            item {
                SettingsSection(
                    title = stringResource(R.string.settings_section_sync),
                    titleTopPadding = 4.dp,
                ) {
                    SettingsRow(
                        title = stringResource(R.string.settings_sync_server),
                        subtitle = if (state.sync.connected) {
                            stringResource(
                                R.string.settings_sync_connected,
                                state.sync.serverName.orEmpty(),
                            )
                        } else {
                            stringResource(R.string.settings_sync_server_note)
                        },
                        showDivider = false,
                        modifier = Modifier.testTag("settings-sync"),
                        interaction = Modifier.clickable(
                            role = Role.Button,
                            onClick = actions.openSync,
                        ),
                        trailing = {
                            SettingsValue(
                                stringResource(
                                    if (state.sync.connected) {
                                        R.string.settings_sync_manage
                                    } else {
                                        R.string.settings_sync_not_connected
                                    },
                                ),
                            )
                        },
                    )
                    if (state.sync.connected) {
                        SettingsRow(
                            title = stringResource(R.string.settings_network),
                            subtitle = stringResource(R.string.settings_network_note),
                            modifier = Modifier.testTag("settings-network"),
                            interaction = Modifier.clickable(
                                role = Role.Button,
                                onClick = actions.openNetwork,
                            ),
                            trailing = {
                                SettingsValue(stringResource(R.string.settings_network_manage))
                            },
                        )
                    }
                    if (state.sync.conflictCount > 0) {
                        SettingsRow(
                            title = stringResource(R.string.settings_conflicts),
                            subtitle = pluralStringResource(
                                R.plurals.conflicts_need_review,
                                state.sync.conflictCount,
                                state.sync.conflictCount,
                            ),
                            modifier = Modifier.testTag("settings-conflicts"),
                            interaction = Modifier.clickable(
                                role = Role.Button,
                                onClick = actions.openConflicts,
                            ),
                            trailing = {
                                SettingsValue(stringResource(R.string.conflicts_review))
                            },
                        )
                    }
                }
            }

            item {
                PermissionsSection()
            }

            item {
                SettingsSection(
                    title = stringResource(R.string.settings_section_data),
                    titleTopPadding = 4.dp,
                ) {
                    SettingsRow(
                        title = stringResource(R.string.settings_backup),
                        subtitle = stringResource(R.string.settings_backup_note),
                        showDivider = false,
                        modifier = Modifier.testTag("settings-backup"),
                        interaction = Modifier.clickable(
                            role = Role.Button,
                            onClick = actions.openData,
                        ),
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_stats_data),
                        subtitle = stringResource(R.string.settings_stats_data_note),
                        modifier = Modifier.testTag("settings-stats-data"),
                        interaction = Modifier.clickable(
                            role = Role.Button,
                            onClick = actions.openStatsData,
                        ),
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_export_logs),
                        subtitle = stringResource(R.string.settings_export_logs_note),
                        modifier = Modifier.testTag("settings-export-logs"),
                        interaction = Modifier.clickable(
                            role = Role.Button,
                            onClick = { confirmLogExport = true },
                        ),
                    )
                    SettingsRow(
                        title = stringResource(R.string.settings_about),
                        subtitle = stringResource(R.string.settings_about_note),
                        modifier = Modifier
                            .testTag("settings-about")
                            .clickable(role = Role.Button, onClick = actions.openAbout),
                        trailing = { SettingsValue(state.version) },
                    )
                }
            }
        }

        GlassChromeStack(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .glassTint(RoundedCornerShape(6.dp), showBorder = true)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_version, state.version),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionsSection() {
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }

    val notificationsGranted = remember(refresh) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
    val localNetworkAvailable = remember {
        Build.VERSION.SDK_INT >= 37 &&
            context.packageManager.definesPermission(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
    val localNetworkGranted = remember(refresh) {
        !localNetworkAvailable ||
            context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) ==
            PackageManager.PERMISSION_GRANTED
    }
    val batteryExempt = remember(refresh) {
        context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refresh++ }
    val localNetworkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refresh++ }

    SettingsSection(
        title = stringResource(R.string.settings_section_permissions),
        titleTopPadding = 4.dp,
    ) {
        SettingsRow(
            title = stringResource(R.string.settings_permission_notifications),
            subtitle = stringResource(R.string.settings_permission_notifications_note),
            showDivider = false,
            enabled = notificationsGranted,
            modifier = Modifier.testTag("settings-permission-notifications"),
            interaction = if (notificationsGranted) {
                Modifier
            } else {
                Modifier.clickable(role = Role.Button) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            trailing = { PermissionValue(granted = notificationsGranted) },
        )
        if (localNetworkAvailable) {
            SettingsRow(
                title = stringResource(R.string.settings_permission_local_network),
                subtitle = stringResource(R.string.settings_permission_local_network_note),
                enabled = localNetworkGranted,
                modifier = Modifier.testTag("settings-permission-local-network"),
                interaction = if (localNetworkGranted) {
                    Modifier
                } else {
                    Modifier.clickable(role = Role.Button) {
                        localNetworkLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                    }
                },
                trailing = { PermissionValue(granted = localNetworkGranted) },
            )
        }
        SettingsRow(
            title = stringResource(R.string.settings_permission_battery),
            subtitle = stringResource(R.string.settings_permission_battery_note),
            enabled = batteryExempt,
            modifier = Modifier.testTag("settings-permission-battery"),
            interaction = if (batteryExempt) {
                Modifier
            } else {
                Modifier.clickable(role = Role.Button) {
                    openBatterySettings(context)
                }
            },
            trailing = { PermissionValue(granted = batteryExempt) },
        )
    }
}

@Composable
private fun PermissionValue(granted: Boolean) {
    SettingsValue(
        stringResource(
            if (granted) {
                R.string.settings_permission_allowed
            } else {
                R.string.settings_permission_allow
            },
        ),
    )
}

private fun openBatterySettings(context: Context) {
    val request = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}"),
    )
    runCatching { context.startActivity(request) }
        .onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
}

@Composable
private fun rescanSubtitle(state: SettingsUiState): String = when {
    state.rescanRunning -> stringResource(R.string.settings_rescan_running)
    state.rescanFailed -> stringResource(R.string.settings_rescan_failed)
    state.rescanResult != null -> stringResource(
        R.string.settings_rescan_result,
        state.rescanResult.added,
        state.rescanResult.updated,
        state.rescanResult.missing,
    )
    else -> stringResource(R.string.settings_rescan_library_note)
}

private fun shareLogs(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(send, context.getString(R.string.settings_export_logs_share)),
    )
}
