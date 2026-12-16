package dev.benyamin.lethe.ui.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun artworkSizePx(
    maxWidthPx: Int,
    viewportHeightPx: Int,
    fixedHeightPx: Int,
    gapPx: Int,
    slots: Int,
    minArtworkPx: Int,
): Int {
    val available = viewportHeightPx - fixedHeightPx - gapPx * slots
    return minOf(maxWidthPx, maxOf(minArtworkPx, available)).coerceAtLeast(0)
}

/**
 * Lays out the artwork square first (sized to absorb leftover height) and the
 * fixed children below it. Reports the natural height when the artwork floor
 * would overflow so the parent scroll container becomes the fallback.
 */
@Composable
internal fun NowPlayingFitColumn(
    viewportHeight: Dp,
    gap: Dp,
    minArtwork: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val viewportPx = with(density) { viewportHeight.roundToPx() }
    val gapPx = with(density) { gap.roundToPx() }
    val minArtworkPx = with(density) { minArtwork.roundToPx() }

    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
        val fixedConstraints = constraints.copy(
            minWidth = 0,
            minHeight = 0,
            maxHeight = Constraints.Infinity,
        )
        val fixedPlaceables = measurables.drop(1).map { measurable ->
            measurable.measure(fixedConstraints)
        }
        val slots = fixedPlaceables.size
        val fixedHeight = fixedPlaceables.sumOf { placeable -> placeable.height }
        val artworkPx = artworkSizePx(
            maxWidthPx = width,
            viewportHeightPx = viewportPx,
            fixedHeightPx = fixedHeight,
            gapPx = gapPx,
            slots = slots,
            minArtworkPx = minArtworkPx,
        )
        val artworkPlaceable = measurables.firstOrNull()?.measure(
            Constraints.fixed(artworkPx, artworkPx),
        )
        val naturalHeight = artworkPx + fixedHeight + gapPx * slots
        val height = maxOf(viewportPx, naturalHeight)

        layout(width, height) {
            var y = 0
            if (artworkPlaceable != null) {
                artworkPlaceable.placeRelative((width - artworkPlaceable.width) / 2, y)
                y += artworkPlaceable.height
                if (fixedPlaceables.isNotEmpty()) {
                    y += gapPx
                }
            }
            fixedPlaceables.forEachIndexed { index, placeable ->
                placeable.placeRelative(0, y)
                y += placeable.height
                if (index < fixedPlaceables.lastIndex) {
                    y += gapPx
                }
            }
        }
    }
}
