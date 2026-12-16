package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import dev.benyamin.lethe.ui.theme.LocalLetheColors

// Also in ic_launcher_foreground.xml and ic_launcher_monochrome.xml.
private const val GLYPH_PATH =
    "M74.0 84.0Q73.2 73.0 72.6 64.9Q72.0 56.9 71.4 51.0Q70.8 45.2 70.1 40.6" +
        "Q69.4 36.1 68.5 32.1Q67.6 28.2 66.4 24.0Q70.0 24.8 73.8 24.8Q77.8 24.8 81.7 24.0" +
        "Q80.7 27.5 79.9 31.5Q79.1 35.4 78.5 40.2Q77.8 45.0 77.3 51.2Q76.9 57.4 76.5 65.5" +
        "Q76.1 73.5 75.8 84.0ZM36.2 45.8Q36.5 44.0 36.7 42.2Q36.8 40.4 36.8 38.6Q36.8 36.7" +
        " 36.6 34.8Q36.5 32.8 36.0 30.6Q40.0 32.3 47.6 33.9Q55.3 35.6 67.2 36.5V38.1" +
        "Q58.7 39.2 52.9 40.5Q47.1 41.7 43.1 43.0Q39.1 44.3 36.2 45.8ZM26.6 62.2Q26.9 60.4" +
        " 27.1 58.6Q27.3 56.8 27.3 54.9Q27.3 51.1 26.3 47.0Q30.5 48.8 38.9 50.4Q47.3 52.0" +
        " 59.9 52.9V54.5Q50.9 55.6 44.6 56.9Q38.3 58.1 34.0 59.4Q29.7 60.7 26.6 62.2ZM36.2" +
        " 78.2Q36.5 76.4 36.7 74.6Q36.8 72.8 36.8 71.0Q36.8 69.1 36.6 67.1Q36.5 65.1 36.0" +
        " 62.9Q40.0 64.7 47.6 66.3Q55.3 67.9 67.2 68.8V70.5Q58.7 71.6 52.9 72.8Q47.1 74.0" +
        " 43.1 75.4Q39.1 76.7 36.2 78.2Z"

private val Glyph: Path = PathParser().parsePathString(GLYPH_PATH).toPath()

@Composable
fun LetheMark(
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    val colors = LocalLetheColors.current
    val glyphColor = if (tint == Color.Unspecified) colors.onPrimary else tint
    Canvas(modifier) {
        val extent = size.minDimension
        drawRoundRect(
            color = colors.primary,
            size = size,
            cornerRadius = CornerRadius(extent * 0.23f),
        )
        val unit = extent / 108f
        val left = (size.width - extent) / 2f
        val top = (size.height - extent) / 2f
        withTransform({
            translate(left, top)
            scale(unit, unit, pivot = Offset.Zero)
        }) {
            drawPath(Glyph, glyphColor)
        }
    }
}
