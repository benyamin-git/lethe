package dev.benyamin.lethe.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.ui.onboarding.OnboardingActions
import dev.benyamin.lethe.ui.onboarding.OnboardingScreen
import dev.benyamin.lethe.ui.onboarding.OnboardingStep
import dev.benyamin.lethe.ui.onboarding.OnboardingUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun skipFinishesOnboardingAndOpensLibrary() {
        val state = mutableStateOf(OnboardingUiState())

        compose.setContent {
            OnboardingHarness(state)
        }

        compose.onNodeWithText("Your music, kept close.").assertExists()
        compose.onNodeWithTag("onboarding-skip").performClick()

        compose.onNodeWithTag("library-screen").assertExists()
    }

    @Test
    fun walksThroughEveryStepAndOpensLibrary() {
        val state = mutableStateOf(OnboardingUiState())

        compose.setContent {
            OnboardingHarness(state)
        }

        compose.onNodeWithTag("onboarding-next").performClick()
        compose.onNodeWithText("Bring your music").assertExists()

        compose.onNodeWithTag("onboarding-next").performClick()
        compose.onNodeWithText("Sync on your terms").assertExists()

        compose.onNodeWithTag("onboarding-next").performClick()
        compose.onNodeWithText("Ready when you are").assertExists()

        compose.onNodeWithTag("onboarding-finish").performClick()
        compose.onNodeWithTag("library-screen").assertExists()
    }

    @androidx.compose.runtime.Composable
    private fun OnboardingHarness(state: MutableState<OnboardingUiState>) {
        LetheTheme {
            val navController = rememberNavController()
            NavHost(navController = navController, startDestination = "onboarding") {
                composable("onboarding") {
                    OnboardingScreen(
                        state = state.value,
                        actions = state.value.actions(state),
                        onFinished = {
                            navController.navigate("library") {
                                popUpTo("onboarding") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable("library") {
                    Text(text = "Library", modifier = Modifier.testTag("library-screen"))
                }
            }
        }
    }
}

private fun OnboardingUiState.actions(state: MutableState<OnboardingUiState>) = OnboardingActions(
    next = { state.value = state.value.copy(step = state.value.step.next()) },
    back = { state.value = state.value.copy(step = state.value.step.previous()) },
    skip = { state.value = state.value.copy(finished = true) },
    importFolder = {},
    finish = { state.value = state.value.copy(finished = true) },
    openSync = {},
)

private fun OnboardingStep.next(): OnboardingStep = when (this) {
    OnboardingStep.Welcome -> OnboardingStep.Import
    OnboardingStep.Import -> OnboardingStep.Connect
    OnboardingStep.Connect, OnboardingStep.Done -> OnboardingStep.Done
}

private fun OnboardingStep.previous(): OnboardingStep = when (this) {
    OnboardingStep.Welcome, OnboardingStep.Import -> OnboardingStep.Welcome
    OnboardingStep.Connect -> OnboardingStep.Import
    OnboardingStep.Done -> OnboardingStep.Connect
}
