package dev.benyamin.lethe.ui.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.components.LetheMark
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.letheSheetColor

/**
 * The install's version, the configured server's version and the licenses that
 * apply to the distributed APK. Everything here is static or read-only; the
 * only network call is the unauthenticated `/version` endpoint.
 */
@Composable
fun AboutScreen(
    state: AboutUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalLetheColors.current
    var showLicenses by remember { mutableStateOf(false) }

    if (showLicenses) {
        LicensesDialog(
            onDismiss = { showLicenses = false },
            onOpenFullNotices = {
                showLicenses = false
                openUrl(context, LICENSES_URL)
            },
        )
    }

    ChromeScreen(
        chrome = { DetailChromeBar(onBack = onBack) },
        modifier = modifier
            .fillMaxSize()
            .testTag("about-screen"),
    ) { topInset ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            DetailHeaderContent(
                title = stringResource(R.string.about_title),
                modifier = Modifier.padding(top = topInset + 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LetheMark(modifier = Modifier.size(56.dp))
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.about_app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(R.string.about_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }

            SettingsSection(title = stringResource(R.string.about_section_app)) {
                SettingsRow(
                    title = stringResource(R.string.about_version),
                    subtitle = stringResource(R.string.about_version_note),
                    showDivider = false,
                    modifier = Modifier.testTag("about-version"),
                    trailing = {
                        SettingsValue(
                            stringResource(
                                R.string.about_version_value,
                                state.version,
                                state.versionCode,
                            ),
                        )
                    },
                )
            }

            SettingsSection(title = stringResource(R.string.about_section_server)) {
                val server = state.server
                if (server == null) {
                    SettingsRow(
                        title = stringResource(R.string.about_server_none),
                        subtitle = stringResource(R.string.about_server_none_note),
                        showDivider = false,
                        modifier = Modifier.testTag("about-server-none"),
                    )
                } else {
                    SettingsRow(
                        title = server.name,
                        subtitle = server.url,
                        modifier = Modifier.testTag("about-server"),
                        trailing = { SettingsValue(stringResource(R.string.about_server_connected)) },
                    )
                    SettingsRow(
                        title = stringResource(R.string.about_server_version),
                        showDivider = false,
                        modifier = Modifier.testTag("about-server-version"),
                        trailing = {
                            SettingsValue(
                                when {
                                    server.loading -> stringResource(
                                        R.string.about_server_checking,
                                    )
                                    server.version != null -> stringResource(
                                        R.string.about_server_version_value,
                                        server.version,
                                    )
                                    else -> stringResource(R.string.about_server_unavailable)
                                },
                            )
                        },
                    )
                }
            }

            SettingsSection(title = stringResource(R.string.about_section_privacy)) {
                Text(
                    text = stringResource(R.string.about_privacy_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(14.dp),
                )
            }

            SettingsSection(title = stringResource(R.string.about_section_source)) {
                SettingsRow(
                    title = stringResource(R.string.about_source),
                    subtitle = stringResource(R.string.about_source_note),
                    showDivider = false,
                    modifier = Modifier
                        .testTag("about-source")
                        .clickable(role = Role.Button) { openUrl(context, SOURCE_URL) },
                    trailing = { SettingsValue(stringResource(R.string.about_source_action)) },
                )
            }

            SettingsSection(title = stringResource(R.string.about_section_legal)) {
                SettingsRow(
                    title = stringResource(R.string.about_app_license),
                    trailing = { SettingsValue(stringResource(R.string.about_license_mit)) },
                )
                SettingsRow(
                    title = stringResource(R.string.about_third_party),
                    subtitle = stringResource(R.string.about_third_party_note),
                    showDivider = false,
                    modifier = Modifier
                        .testTag("about-third-party")
                        .clickable(role = Role.Button) { showLicenses = true },
                    trailing = { SettingsValue(stringResource(R.string.about_licenses_view)) },
                )
            }
        }
    }
    }
}

@Composable
private fun LicensesDialog(
    onDismiss: () -> Unit,
    onOpenFullNotices: () -> Unit,
) {
    val entries = stringArrayResource(R.array.about_license_entries)

    AlertDialog(
            containerColor = letheSheetColor(),
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("about-licenses-dialog"),
        title = { Text(stringResource(R.string.about_licenses_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                entries.forEach { entry ->
                    Text(
                        text = entry,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onOpenFullNotices,
                modifier = Modifier.testTag("about-licenses-full"),
            ) {
                Text(stringResource(R.string.about_licenses_full))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("about-licenses-close"),
            ) {
                Text(stringResource(R.string.about_licenses_close))
            }
        },
    )
}

private fun openUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private const val SOURCE_URL = "https://github.com/benyamin-git/lethe"
private const val LICENSES_URL = "$SOURCE_URL/blob/main/docs/licenses.md"
