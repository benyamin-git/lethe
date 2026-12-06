package dev.benyamin.lethe

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.benyamin.lethe.ui.LetheRoot
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class NavigationTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<HiltTestActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun bottomNavOpensEachTopLevelScreen() {
        compose.setContent { LetheRoot() }

        compose.onNodeWithTag("placeholder-title").assertTextEquals("Library")

        compose.onNodeWithTag("nav-search").performClick()
        compose.onNodeWithTag("placeholder-title").assertTextEquals("Search")

        compose.onNodeWithTag("nav-stats").performClick()
        compose.onNodeWithTag("placeholder-title").assertTextEquals("Stats")

        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-screen").assertExists()

        compose.onNodeWithTag("nav-library").performClick()
        compose.onNodeWithTag("placeholder-title").assertTextEquals("Library")
    }

    @Test
    fun wideWindowKeepsOnePaneCappedAt640Dp() {
        compose.setContent {
            Box(
                modifier = Modifier
                    .requiredWidth(1000.dp)
                    .requiredHeight(800.dp),
            ) {
                LetheRoot()
            }
        }

        compose.onNodeWithTag("lethe-content").assertWidthIsEqualTo(640.dp)
        compose.onAllNodesWithTag("placeholder-title").assertCountEquals(1)
    }
}
