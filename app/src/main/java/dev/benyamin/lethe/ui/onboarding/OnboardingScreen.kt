package dev.benyamin.lethe.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.OutlinedButton
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.LetheMark
import dev.benyamin.lethe.ui.theme.LocalLetheColors

data class OnboardingActions(
    val next: () -> Unit,
    val back: () -> Unit,
    val skip: () -> Unit,
    val importFolder: (android.net.Uri) -> Unit,
    val finish: () -> Unit,
    val openSync: () -> Unit,
)

@Composable
fun OnboardingScreen(
    state: OnboardingUiState,
    actions: OnboardingActions,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let { picked -> actions.importFolder(picked) } }

    LaunchedEffect(state.finished) {
        if (state.finished) onFinished()
    }

    BackHandler(enabled = state.step != OnboardingStep.Welcome) {
        actions.back()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .testTag("onboarding-screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.step != OnboardingStep.Welcome) {
                IconButton(
                    onClick = actions.back,
                    modifier = Modifier.testTag("onboarding-back"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_back),
                        contentDescription = stringResource(R.string.onboarding_back),
                        tint = colors.onSurface,
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }
            Spacer(modifier = Modifier.weight(1f))
            if (state.step != OnboardingStep.Done) {
                TextButton(
                    onClick = actions.skip,
                    modifier = Modifier.testTag("onboarding-skip"),
                ) {
                    Text(stringResource(R.string.onboarding_skip))
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LetheMark(modifier = Modifier.size(56.dp))

            if (state.step != OnboardingStep.Done) {
                Text(
                    text = stringResource(
                        R.string.onboarding_step,
                        state.step.ordinal + 1,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                )
            }

            when (state.step) {
                OnboardingStep.Welcome -> WelcomeStep(actions)
                OnboardingStep.Import -> ImportStep(state, actions, onChooseFolder = {
                    folderPicker.launch(null)
                })
                OnboardingStep.Connect -> ConnectStep(state, actions)
                OnboardingStep.Done -> DoneStep(state, actions)
            }
        }
    }
}

@Composable
private fun WelcomeStep(actions: OnboardingActions) {
    val colors = LocalLetheColors.current

    StepTitle(stringResource(R.string.onboarding_welcome_title))
    Text(
        text = stringResource(R.string.onboarding_welcome_body),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onSurface,
    )

    AccentPanel(
        title = stringResource(R.string.onboarding_welcome_panel_title),
        note = stringResource(R.string.onboarding_welcome_panel_note),
    )

    Button(
        onClick = actions.next,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("onboarding-next"),
    ) {
        Text(stringResource(R.string.onboarding_get_started))
    }
}

@Composable
private fun ImportStep(
    state: OnboardingUiState,
    actions: OnboardingActions,
    onChooseFolder: () -> Unit,
) {
    val colors = LocalLetheColors.current

    StepTitle(stringResource(R.string.onboarding_import_title))
    Text(
        text = stringResource(R.string.onboarding_import_body),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onSurface,
    )

    OutlinedButton(
        onClick = onChooseFolder,
        enabled = !state.importing,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("onboarding-choose-folder"),
    ) {
        Text(
            stringResource(
                if (state.importResult == null) {
                    R.string.onboarding_choose_folder
                } else {
                    R.string.onboarding_choose_another_folder
                },
            ),
        )
    }

    if (state.importing) {
        val progress = state.importProgress
        if (progress != null && progress.total > 0) {
            LinearProgressIndicator(
                progress = { progress.copied.toFloat() / progress.total },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(
                    R.string.onboarding_importing,
                    progress.copied,
                    progress.total,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                text = stringResource(R.string.onboarding_importing_preparing),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
    }

    state.importResult?.let { result ->
        Text(
            text = pluralStringResource(
                R.plurals.onboarding_import_result,
                result.imported,
                result.imported,
                result.skipped,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.profit,
        )
    }

    if (state.importFailed) {
        Text(
            text = stringResource(R.string.onboarding_import_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
    }

    Button(
        onClick = actions.next,
        enabled = !state.importing,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("onboarding-next"),
    ) {
        Text(stringResource(R.string.onboarding_continue))
    }
}

@Composable
private fun ConnectStep(
    state: OnboardingUiState,
    actions: OnboardingActions,
) {
    val colors = LocalLetheColors.current

    StepTitle(stringResource(R.string.onboarding_connect_title))
    Text(
        text = stringResource(R.string.onboarding_connect_body),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onSurface,
    )

    AccentPanel(
        title = stringResource(R.string.onboarding_connect_panel_title),
        note = stringResource(R.string.onboarding_connect_panel_note),
    )
    Text(
        text = stringResource(R.string.onboarding_connect_note),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
    )

    if (state.serverConnected) {
        Text(
            text = stringResource(R.string.onboarding_connect_connected),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.profit,
            modifier = Modifier.testTag("onboarding-connected"),
        )
    }

    OutlinedButton(
        onClick = actions.openSync,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("onboarding-connect-server"),
    ) {
        Text(
            stringResource(
                if (state.serverConnected) {
                    R.string.onboarding_connect_review
                } else {
                    R.string.onboarding_connect_action
                },
            ),
        )
    }

    Button(
        onClick = actions.next,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("onboarding-next"),
    ) {
        Text(stringResource(R.string.onboarding_continue))
    }
}

@Composable
private fun DoneStep(
    state: OnboardingUiState,
    actions: OnboardingActions,
) {
    val colors = LocalLetheColors.current
    val imported = state.importResult?.imported ?: 0

    StepTitle(stringResource(R.string.onboarding_done_title))
    Text(
        text = if (imported > 0) {
            pluralStringResource(
                R.plurals.onboarding_done_body_with_import,
                imported,
                imported,
            )
        } else {
            stringResource(R.string.onboarding_done_body)
        },
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onSurface,
    )

    Button(
        onClick = actions.finish,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("onboarding-finish"),
    ) {
        Text(stringResource(R.string.onboarding_open_library))
    }
}

@Composable
private fun StepTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge,
        color = LocalLetheColors.current.onSurface,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun AccentPanel(title: String, note: String) {
    val colors = LocalLetheColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.primarySurface)
            .border(1.dp, colors.primaryLine, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.primary,
        )
        Text(
            text = note,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
    }
}
