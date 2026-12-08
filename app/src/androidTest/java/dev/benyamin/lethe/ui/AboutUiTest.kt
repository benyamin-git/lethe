package dev.benyamin.lethe.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.ui.settings.AboutScreen
import dev.benyamin.lethe.ui.settings.AboutServerUi
import dev.benyamin.lethe.ui.settings.AboutUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun withoutAServerShowsTheAppVersionAndPrivacyNote() {
        compose.setContent {
            LetheTheme {
                AboutScreen(
                    state = AboutUiState(version = "0.1.0", versionCode = 1),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("0.1.0 (1)").assertIsDisplayed()
        compose.onNodeWithTag("about-server-none").assertIsDisplayed()
        compose.onNodeWithText(
            "No accounts, no telemetry and no crash reporting. " +
                "Your library, playlists and listening history stay on this device " +
                "unless you connect a server you own.",
        ).assertIsDisplayed()
    }

    @Test
    fun connectedServerShowsItsVersionAndTheLicenseDialogOpens() {
        compose.setContent {
            LetheTheme {
                AboutScreen(
                    state = AboutUiState(
                        version = "0.1.0",
                        versionCode = 1,
                        server = AboutServerUi(
                            name = "Home",
                            url = "https://lethe.example.com",
                            version = "0.1.0",
                        ),
                    ),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag("about-server").assertIsDisplayed()
        compose.onNodeWithTag("about-server-version").assertIsDisplayed()
        compose.onNodeWithText("0.1.0").assertExists()
        compose.onNodeWithTag("about-screen")
            .performScrollToNode(hasTestTag("about-third-party"))
        compose.onNodeWithTag("about-third-party").performClick()

        compose.onNodeWithTag("about-licenses-dialog").assertIsDisplayed()
        compose.onNodeWithText("TagLib 2.3.2 — LGPL-2.1 or MPL-1.1").assertIsDisplayed()
        compose.onNodeWithTag("about-licenses-close").performClick()
        compose.onNodeWithTag("about-licenses-dialog").assertDoesNotExist()
    }

    @Test
    fun unavailableServerVersionIsLabelled() {
        compose.setContent {
            LetheTheme {
                AboutScreen(
                    state = AboutUiState(
                        server = AboutServerUi(
                            name = "Home",
                            url = "http://192.0.2.10:7412",
                            unavailable = true,
                        ),
                    ),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Unavailable").assertIsDisplayed()
    }
}
