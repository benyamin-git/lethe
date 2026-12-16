package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.benyamin.lethe.ui.theme.GlassChromeStack
import dev.benyamin.lethe.ui.theme.hazeContentSource
import dev.benyamin.lethe.ui.theme.screenBackground

/**
 * Full-screen layout with a pinned glass chrome stack over scrolling content.
 * The chrome background spans behind the status bar; [content] receives the
 * measured chrome height as [topInset] so its scroll containers can start
 * below the bar and still draw content underneath it.
 */
@Composable
fun ChromeScreen(
    chrome: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (topInset: Dp) -> Unit,
) {
    SubcomposeLayout(modifier.fillMaxSize().screenBackground()) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight

        val chromePlaceables = subcompose("chrome") {
            GlassChromeStack(
                modifier = Modifier.fillMaxWidth(),
                fadeBottomEdge = true,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                ) {
                    chrome()
                }
            }
        }.map { measurable ->
            measurable.measure(
                Constraints(
                    minWidth = width,
                    maxWidth = width,
                    minHeight = 0,
                    maxHeight = Constraints.Infinity,
                ),
            )
        }
        val chromeHeight = chromePlaceables.maxOfOrNull { it.height } ?: 0
        val topInset = chromeHeight.toDp()

        val contentPlaceables = subcompose("content") {
            Box(modifier = Modifier.fillMaxSize().hazeContentSource()) {
                content(topInset)
            }
        }.map { measurable -> measurable.measure(constraints) }

        layout(width, height) {
            contentPlaceables.forEach { placeable -> placeable.placeRelative(0, 0) }
            chromePlaceables.forEach { placeable ->
                placeable.placeRelative((width - placeable.width) / 2, 0)
            }
        }
    }
}
