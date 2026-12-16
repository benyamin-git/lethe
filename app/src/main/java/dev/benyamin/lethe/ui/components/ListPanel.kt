package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.ui.theme.LocalGlassEnabled
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.LocalLetheGlass
import dev.benyamin.lethe.ui.theme.glassSub

/** One grouped panel for homogeneous rows such as tracks, playlists or artists. */
@Composable
fun ListPanel(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier.glassSub(shape),
        content = content,
    )
}

enum class PanelRowPosition { Single, First, Middle, Last }

fun panelRowPosition(index: Int, count: Int): PanelRowPosition = when {
    count <= 1 -> PanelRowPosition.Single
    index == 0 -> PanelRowPosition.First
    index == count - 1 -> PanelRowPosition.Last
    else -> PanelRowPosition.Middle
}

/**
 * The glass-sub surface for one row of a lazy grouped panel. Only outer edges
 * carry borders; internal dividers stay with the row content. No per-row shadow.
 */
@Composable
fun Modifier.panelRow(position: PanelRowPosition): Modifier {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val shape = when (position) {
        PanelRowPosition.Single -> RoundedCornerShape(12.dp)
        PanelRowPosition.First -> RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
        PanelRowPosition.Last -> RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
        PanelRowPosition.Middle -> RectangleShape
    }
    val sheen = Brush.linearGradient(
        colorStops = arrayOf(0f to glass.sheenSub, 0.52f to Color.Transparent),
    )
    val topEdge = position == PanelRowPosition.First || position == PanelRowPosition.Single
    val bottomEdge = position == PanelRowPosition.Last || position == PanelRowPosition.Single

    return this
        .clip(shape)
        .background(if (glassOn) glass.panelSub else colors.surface1, shape)
        .then(if (glassOn) Modifier.background(sheen, shape) else Modifier)
        .drawWithContent {
            drawContent()
            val stroke = 1.dp.toPx()
            val half = stroke / 2f
            val border = colors.outlineVariant
            drawLine(border, Offset(half, 0f), Offset(half, size.height), stroke)
            drawLine(
                border,
                Offset(size.width - half, 0f),
                Offset(size.width - half, size.height),
                stroke,
            )
            if (topEdge) {
                drawLine(border, Offset(0f, half), Offset(size.width, half), stroke)
                if (glassOn) {
                    drawLine(
                        glass.edge,
                        Offset(0f, 1.dp.toPx()),
                        Offset(size.width, 1.dp.toPx()),
                        stroke,
                    )
                }
            }
            if (bottomEdge) {
                drawLine(
                    border,
                    Offset(0f, size.height - half),
                    Offset(size.width, size.height - half),
                    stroke,
                )
            }
        }
}
