package dev.benyamin.lethe.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

internal fun sectionGapPx(
    viewportPx: Int,
    contentPx: Int,
    children: Int,
    minGapPx: Int,
    maxGapPx: Int,
): Int {
    if (children <= 1) {
        return 0
    }
    return ((viewportPx - contentPx) / (children - 1))
        .coerceIn(minGapPx, maxGapPx)
}

/**
 * A vertical stack that spreads its children across the viewport with a gap
 * clamped between [minGap] and [maxGap]. When the content is taller than the
 * viewport the stack reports its natural height and the parent scrolls.
 *
 * Only use it for a small, fixed set of children: every child is measured with
 * unbounded height, so lazy or very tall content belongs in a `LazyColumn`.
 */
@Composable
internal fun SpacedColumn(
    viewportHeight: Dp,
    minGap: Dp,
    maxGap: Dp,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val viewportPx = with(density) { viewportHeight.roundToPx() }
    val minGapPx = with(density) { minGap.roundToPx() }
    val maxGapPx = with(density) { maxGap.roundToPx() }

    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val childConstraints = constraints.copy(
            minHeight = 0,
            maxHeight = Constraints.Infinity,
        )
        val placeables = measurables.map { measurable ->
            measurable.measure(childConstraints)
        }
        val contentPx = placeables.sumOf { placeable -> placeable.height }
        val gapPx = sectionGapPx(
            viewportPx = viewportPx,
            contentPx = contentPx,
            children = placeables.size,
            minGapPx = minGapPx,
            maxGapPx = maxGapPx,
        )
        val slots = (placeables.size - 1).coerceAtLeast(0)
        val naturalPx = contentPx + gapPx * slots
        val heightPx = maxOf(viewportPx, naturalPx)
        val widthPx = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            placeables.maxOfOrNull { placeable -> placeable.width } ?: 0
        }

        layout(widthPx, heightPx) {
            var y = ((heightPx - naturalPx) / 2).coerceAtLeast(0)
            placeables.forEachIndexed { index, placeable ->
                val x = when (horizontalAlignment) {
                    Alignment.CenterHorizontally -> (widthPx - placeable.width) / 2
                    Alignment.End -> widthPx - placeable.width
                    else -> 0
                }
                placeable.placeRelative(x, y)
                y += placeable.height
                if (index < placeables.lastIndex) {
                    y += gapPx
                }
            }
        }
    }
}
