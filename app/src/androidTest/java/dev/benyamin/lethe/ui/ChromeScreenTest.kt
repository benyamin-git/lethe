package dev.benyamin.lethe.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.theme.LetheTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChromeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun measuredChromeHeightIsPassedAsTopInset() {
        var chromeHeight by mutableStateOf(56.dp)
        var topInset: Dp? = null

        compose.setContent {
            LetheTheme {
                ChromeScreen(
                    chrome = { Box(Modifier.fillMaxWidth().height(chromeHeight)) },
                ) { inset ->
                    topInset = inset
                }
            }
        }
        compose.waitForIdle()
        val first = topInset
        assertNotNull(first)

        compose.runOnIdle { chromeHeight = 80.dp }
        compose.waitForIdle()

        assertEquals(24f, topInset!!.value - first!!.value, 0.5f)
    }

    @Test
    fun chromeChildrenStackVertically() {
        compose.setContent {
            LetheTheme {
                ChromeScreen(
                    chrome = {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(24.dp)
                                .testTag("chrome-first"),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .testTag("chrome-second"),
                        )
                    },
                ) { _ -> }
            }
        }
        compose.waitForIdle()

        val first = compose.onNodeWithTag("chrome-first").getUnclippedBoundsInRoot()
        val second = compose.onNodeWithTag("chrome-second").getUnclippedBoundsInRoot()
        assertTrue(
            "Second chrome child should sit below the first",
            second.top >= first.bottom,
        )
    }
}
