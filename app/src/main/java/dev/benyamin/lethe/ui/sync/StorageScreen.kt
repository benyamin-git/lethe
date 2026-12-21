package dev.benyamin.lethe.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.settings.SettingsRow
import dev.benyamin.lethe.ui.settings.SettingsSection
import dev.benyamin.lethe.ui.settings.SettingsValue
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.util.FileSize

/**
 * Local and server storage plus the exclusion shortcut. Every number is read
 * from the same rows the mirror uses, so it matches `du` within rounding.
 */
@Composable
fun StorageScreen(
    state: StorageUiState,
    actions: StorageActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    ChromeScreen(
        chrome = { DetailChromeBar(onBack = onBack) },
        modifier = modifier
            .fillMaxSize()
            .testTag("storage-screen"),
    ) { topInset ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            DetailHeaderContent(
                title = stringResource(R.string.storage_title),
                modifier = Modifier.padding(top = topInset + 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
            SettingsSection(title = stringResource(R.string.storage_section_device)) {
                SettingsRow(
                    title = stringResource(R.string.storage_local_library),
                    subtitle = stringResource(R.string.storage_local_library_note),
                    showDivider = false,
                    modifier = Modifier.testTag("storage-local"),
                    trailing = { SettingsValue(FileSize.format(state.localBytes)) },
                )
                SettingsRow(
                    title = stringResource(R.string.storage_free_space),
                    modifier = Modifier.testTag("storage-free"),
                    trailing = { SettingsValue(FileSize.format(state.freeBytes)) },
                )
                if (state.missingBlobs > 0) {
                    SettingsRow(
                        title = stringResource(R.string.storage_pending),
                        subtitle = if (state.lowStorage) {
                            stringResource(
                                R.string.storage_low_space_note,
                                FileSize.format(state.shortfallBytes),
                            )
                        } else {
                            pluralStringResource(
                                R.plurals.storage_pending_count,
                                state.missingBlobs,
                                state.missingBlobs,
                            )
                        },
                        modifier = Modifier.testTag("storage-pending"),
                        trailing = { SettingsValue(FileSize.format(state.missingBytes)) },
                    )
                }
            }

            SettingsSection(title = stringResource(R.string.storage_server_section)) {
                when {
                    !state.serverConfigured -> SettingsRow(
                        title = stringResource(R.string.storage_server_row),
                        subtitle = stringResource(R.string.storage_server_unavailable),
                        showDivider = false,
                        modifier = Modifier.testTag("storage-server-none"),
                    )
                    state.serverLoading -> SettingsRow(
                        title = stringResource(R.string.storage_server_row),
                        subtitle = stringResource(R.string.storage_server_loading),
                        showDivider = false,
                        modifier = Modifier.testTag("storage-server-loading"),
                        trailing = {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        },
                    )
                    state.server != null -> {
                        val usage = state.server.quotaBytes?.let { quota ->
                            stringResource(
                                R.string.storage_server_usage,
                                FileSize.format(state.server.usedBytes),
                                FileSize.format(quota),
                            )
                        } ?: stringResource(
                            R.string.storage_server_usage_no_quota,
                            FileSize.format(state.server.usedBytes),
                        )
                        SettingsRow(
                            title = stringResource(R.string.storage_server_row),
                            subtitle = pluralStringResource(
                                R.plurals.storage_server_counts,
                                state.server.trackCount,
                                state.server.trackCount,
                                state.server.deviceCount,
                            ),
                            showDivider = false,
                            modifier = Modifier.testTag("storage-server"),
                            trailing = { SettingsValue(usage) },
                        )
                    }
                    else -> SettingsRow(
                        title = stringResource(R.string.storage_server_row),
                        subtitle = stringResource(R.string.storage_server_unreachable),
                        showDivider = false,
                        modifier = Modifier.testTag("storage-server-failed"),
                    )
                }
            }

            SettingsSection(title = stringResource(R.string.storage_section_exclusions)) {
                SettingsRow(
                    title = stringResource(R.string.storage_excluded_count),
                    subtitle = stringResource(R.string.storage_excluded_note),
                    showDivider = false,
                    modifier = Modifier
                        .testTag("storage-exclusions")
                        .clickable(role = Role.Button, onClick = actions.openExclusions),
                    trailing = {
                        SettingsValue(
                            pluralStringResource(
                                R.plurals.storage_exclusions_count,
                                state.exclusions.size,
                                state.exclusions.size,
                            ),
                        )
                    },
                )
            }

            Button(
                onClick = actions.restoreAll,
                enabled = state.exclusions.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag("storage-restore-all"),
            ) {
                Text(stringResource(R.string.storage_restore_all))
            }
            Text(
                text = stringResource(R.string.storage_restore_all_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )
        }
    }
    }
}
