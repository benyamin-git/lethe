package dev.benyamin.lethe.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.settings.NetworkPolicy
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.settings.SettingsSection
import dev.benyamin.lethe.ui.settings.SettingsSwitchRow
import dev.benyamin.lethe.ui.theme.LocalLetheColors

data class NetworkSettingsActions(
    val back: () -> Unit,
    val setAllowMetered: (Boolean) -> Unit,
    val setAllowRoaming: (Boolean) -> Unit,
)

/**
 * Audio-only network policy. Metadata sync never waits for a permitted
 * network, so there is deliberately no switch for it.
 */
@Composable
fun NetworkSettingsScreen(
    policy: NetworkPolicy,
    actions: NetworkSettingsActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    ChromeScreen(
        chrome = { DetailChromeBar(onBack = actions.back) },
        modifier = modifier
            .fillMaxSize()
            .testTag("network-screen"),
    ) { topInset ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            DetailHeaderContent(
                title = stringResource(R.string.network_title),
                modifier = Modifier.padding(top = topInset + 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
            SettingsSection(title = stringResource(R.string.network_section_transfers)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.network_allow_metered),
                    subtitle = stringResource(R.string.network_allow_metered_note),
                    checked = policy.allowMetered,
                    onCheckedChange = actions.setAllowMetered,
                    showDivider = false,
                    modifier = Modifier.testTag("network-allow-metered"),
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.network_allow_roaming),
                    subtitle = stringResource(R.string.network_allow_roaming_note),
                    checked = policy.allowRoaming,
                    onCheckedChange = actions.setAllowRoaming,
                    modifier = Modifier.testTag("network-allow-roaming"),
                )
            }
            Text(
                text = stringResource(R.string.network_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier
                    .padding(start = 4.dp, top = 8.dp, end = 4.dp)
                    .testTag("network-note"),
            )
        }
    }
    }
}
