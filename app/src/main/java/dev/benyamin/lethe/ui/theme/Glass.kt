package dev.benyamin.lethe.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource

/** Whether the user picked glass surfaces in Appearance settings. */
val LocalGlassEnabled = staticCompositionLocalOf { true }

/** Captured backdrop for glass surfaces on the current screen. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * Blurred chrome or panel over the current backdrop. Falls back to [solidColor]
 * when glass is off or the screen has no backdrop.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    solidColor: Color = LocalLetheColors.current.surface2,
    border: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalLetheColors.current
    val dark = LocalLetheDark.current
    val haze = LocalHazeState.current
    val glass = LocalGlassEnabled.current && haze != null
    val style = remember {
        HazeBlurStyle {
            blurRadius(9.dp)
            colorEffects(
                listOf(
                    HazeColorEffect.colorFilter(
                        ColorFilter.colorMatrix(
                            ColorMatrix().apply { setToSaturation(1.12f) },
                        ),
                    ),
                ),
            )
        }
    }
    val blur = if (haze != null && LocalGlassEnabled.current) {
        Modifier.hazeBlur(input = HazeInput.Sources(haze), style = style)
    } else {
        Modifier
    }
    val tint = if (dark) {
        colors.surface1.copy(alpha = 0.14f)
    } else {
        Color.White.copy(alpha = 0.60f)
    }
    val sheen = Color.White.copy(alpha = if (dark) 0.03f else 0.18f)

    Box(
        modifier = modifier
            .clip(shape)
            .then(blur)
            .background(if (glass) tint else solidColor)
            .then(
                if (glass) {
                    Modifier.drawBehind {
                        drawRect(
                            Brush.linearGradient(
                                colors = listOf(sheen, Color.Transparent),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            ),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .then(
                if (border) {
                    Modifier.border(1.dp, colors.outlineVariant, shape)
                } else {
                    Modifier
                },
            ),
        content = content,
    )
}

/** Quiet neutral field behind every non-Now-Playing screen. */
@Composable
fun QuietField(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val colors = LocalLetheColors.current
    val dark = LocalLetheDark.current
    val poolA = if (dark) colors.outlineVariant else colors.surface4
    val poolB = if (dark) colors.surface4 else colors.surface2

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .then(
                if (hazeState != null) Modifier.hazeSource(hazeState) else Modifier,
            )
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(poolA, Color.Transparent),
                        center = Offset(size.width * 0.22f, 0f),
                        radius = size.width * 0.85f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(poolB, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.34f),
                        radius = size.width * 0.70f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(poolA, Color.Transparent),
                        center = Offset(size.width * 0.82f, size.height * 0.56f),
                        radius = size.width * 0.60f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(poolA, Color.Transparent),
                        center = Offset(size.width * 0.30f, size.height),
                        radius = size.width * 0.90f,
                    ),
                )
            },
    )
}
