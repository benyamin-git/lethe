package dev.benyamin.lethe.ui.theme

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import java.util.Random

@Immutable
data class LetheGlass(
    val panel: Color,
    val sheet: Color,
    val menu: Color,
    val chrome: Color,
    val panelSub: Color,
    val tint: Color,
    val tile: Color,
    val hover: Color,
    val sheen: Color,
    val sheenSub: Color,
    val edge: Color,
    val controlSheen: Color,
    val controlSheenSoft: Color,
    val controlEdge: Color,
    val controlShade: Color,
    val shadow: Color,
    val lift: Dp,
    val chromeLift: Dp,
    val subLift: Dp,
    val blur: Dp,
    val poolA: Color,
    val poolB: Color,
    val vignette: Color,
    val noiseAlpha: Float,
)

private fun color(hex: Int): Color = Color(hex.toLong())
private fun color(hex: Long): Color = Color(hex)

fun glassFor(mode: ThemeMode): LetheGlass = when (mode) {
    ThemeMode.Light, ThemeMode.System -> LetheGlass(
        panel = color(0x5CFFFFFF),
        sheet = color(0xBDFFFFFF),
        menu = color(0xA3FFFFFF),
        chrome = color(0xA3FFFFFF),
        panelSub = color(0x3DFFFFFF),
        tint = color(0x2EFFFFFF),
        tile = color(0x0B1C1C1C),
        hover = color(0xADE2E2E2),
        sheen = color(0x29FFFFFF),
        sheenSub = color(0x24FFFFFF),
        edge = color(0x73FFFFFF),
        controlSheen = color(0x70FFFFFF),
        controlSheenSoft = color(0x1FFFFFFF),
        controlEdge = color(0xCCFFFFFF),
        controlShade = color(0x0D000000),
        shadow = Color.Black.copy(alpha = 0.22f),
        lift = 8.dp,
        chromeLift = 6.dp,
        subLift = 2.dp,
        blur = 9.dp,
        poolA = color(0x3835639C),
        poolB = color(0x1A35639C),
        vignette = color(0x291C1C1C),
        noiseAlpha = 0.04f,
    )
    ThemeMode.Dark -> LetheGlass(
        panel = color(0x24141414),
        sheet = color(0x24141414),
        menu = color(0xAD141414),
        chrome = color(0xAD141414),
        panelSub = color(0x1A0A0A0A),
        tint = color(0x0EFFFFFF),
        tile = color(0x0BFFFFFF),
        hover = color(0x422D2D2D),
        sheen = color(0x08FFFFFF),
        sheenSub = color(0x06FFFFFF),
        edge = color(0x12FFFFFF),
        controlSheen = color(0x2BFFFFFF),
        controlSheenSoft = color(0x0DFFFFFF),
        controlEdge = color(0x3DFFFFFF),
        controlShade = color(0x66000000),
        shadow = Color.Black.copy(alpha = 0.55f),
        lift = 8.dp,
        chromeLift = 6.dp,
        subLift = 2.dp,
        blur = 9.dp,
        poolA = color(0x247DAEEC),
        poolB = color(0x0D7DAEEC),
        vignette = color(0x73000000),
        noiseAlpha = 0.03f,
    )
    ThemeMode.Oled -> LetheGlass(
        panel = color(0x24141414),
        sheet = color(0x24141414),
        menu = color(0xAD141414),
        chrome = color(0xAD000000),
        panelSub = color(0x1A0A0A0A),
        tint = color(0x0FFFFFFF),
        tile = color(0x0FFFFFFF),
        hover = color(0x422D2D2D),
        sheen = color(0x08FFFFFF),
        sheenSub = color(0x06FFFFFF),
        edge = color(0x12FFFFFF),
        controlSheen = color(0x2EFFFFFF),
        controlSheenSoft = color(0x0EFFFFFF),
        controlEdge = color(0x40FFFFFF),
        controlShade = color(0x6B000000),
        shadow = Color.Black.copy(alpha = 0.50f),
        lift = 8.dp,
        chromeLift = 6.dp,
        subLift = 2.dp,
        blur = 9.dp,
        poolA = color(0x247DAEEC),
        poolB = color(0x0D7DAEEC),
        vignette = color(0x73000000),
        noiseAlpha = 0.03f,
    )
}

val LocalLetheGlass = staticCompositionLocalOf { glassFor(ThemeMode.Light) }

/** Whether the user picked glass surfaces in Appearance settings. */
val LocalGlassEnabled = staticCompositionLocalOf { true }

/** Shared backdrop captured for glass surfaces on the current shell. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

@Composable
fun letheSheetColor(): Color {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val on = LocalGlassEnabled.current
    return if (on) glass.sheet else colors.surface4
}

@Composable
fun letheMenuColor(): Color {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val on = LocalGlassEnabled.current
    return if (on) glass.menu else colors.surface3
}

@Composable
fun letheFieldColor(): Color {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    return if (LocalGlassEnabled.current) glass.panelSub else colors.surface1
}

@Composable
fun letheTintColor(): Color {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    return if (LocalGlassEnabled.current) glass.tint else colors.surface3
}

@Composable
fun letheTextFieldColors(): androidx.compose.material3.TextFieldColors {
    val colors = LocalLetheColors.current
    return androidx.compose.material3.OutlinedTextFieldDefaults.colors(
        focusedContainerColor = letheFieldColor(),
        unfocusedContainerColor = letheFieldColor(),
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.outlineVariant,
        cursorColor = colors.primary,
        focusedTextColor = colors.onSurface,
        unfocusedTextColor = colors.onSurface,
    )
}

@Composable
private fun hazeModifier(
    tintColor: Color,
    fallbackColor: Color,
    mask: Brush? = null,
): Modifier {
    val glassOn = LocalGlassEnabled.current
    val haze = LocalHazeState.current
    val glass = LocalLetheGlass.current
    if (!glassOn || haze == null) return Modifier
    return Modifier.hazeEffect(state = haze) {
        blurRadius = glass.blur
        tints = listOf(HazeTint(tintColor))
        backgroundColor = Color.Transparent
        noiseFactor = 0f
        fallbackTint = HazeTint(fallbackColor.copy(alpha = 0.96f))
        this.mask = mask
    }
}

private val ChromeBottomFade = Brush.verticalGradient(
    colorStops = arrayOf(
        0f to Color.White,
        0.85f to Color.White,
        1f to Color.Transparent,
    ),
)

/** Panel tier: the one blur tier, with fill, sheen, hairline, lit top edge and lift. */
@Composable
fun Modifier.glassPanel(
    shape: Shape = RoundedCornerShape(12.dp),
    borderColor: Color? = null,
    litTopEdge: Boolean = true,
): Modifier {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val haze = LocalHazeState.current
    val canBlur = glassOn && haze != null
    val border = borderColor ?: colors.outlineVariant
    val sheen = Brush.linearGradient(
        colorStops = arrayOf(0f to glass.sheen, 0.46f to Color.Transparent),
    )
    return this
        .then(
            if (glassOn) {
                Modifier.shadow(
                    elevation = glass.lift,
                    shape = shape,
                    clip = false,
                    ambientColor = glass.shadow,
                    spotColor = glass.shadow,
                )
            } else {
                Modifier
            },
        )
        .clip(shape)
        .then(
            if (canBlur) {
                hazeModifier(tintColor = glass.panel, fallbackColor = colors.surface2)
            } else if (glassOn) {
                Modifier.background(glass.panel, shape)
            } else {
                Modifier.background(colors.surface2, shape)
            },
        )
        .then(if (glassOn) Modifier.background(sheen, shape) else Modifier)
        .border(1.dp, if (glassOn) border else colors.outlineVariant, shape)
        .then(
            if (glassOn && litTopEdge) {
                Modifier.drawWithContent {
                    drawContent()
                    drawLine(
                        color = glass.edge,
                        start = Offset.Zero,
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            } else {
                Modifier
            },
        )
}

/** Sub tier: fill, sheen, hairline and small lift. Never blurs. */
@Composable
fun Modifier.glassSub(
    shape: Shape = RoundedCornerShape(12.dp),
    borderColor: Color? = null,
    litTopEdge: Boolean = true,
): Modifier {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val border = borderColor ?: colors.outlineVariant
    val sheen = Brush.linearGradient(
        colorStops = arrayOf(0f to glass.sheenSub, 0.52f to Color.Transparent),
    )
    return this
        .then(
            if (glassOn) {
                Modifier.shadow(
                    elevation = glass.subLift,
                    shape = shape,
                    clip = false,
                    ambientColor = glass.shadow,
                    spotColor = glass.shadow,
                )
            } else {
                Modifier
            },
        )
        .clip(shape)
        .background(if (glassOn) glass.panelSub else colors.surface1, shape)
        .then(if (glassOn) Modifier.background(sheen, shape) else Modifier)
        .border(1.dp, if (glassOn) border else colors.outlineVariant, shape)
        .then(
            if (glassOn && litTopEdge) {
                Modifier.drawWithContent {
                    drawContent()
                    drawLine(
                        color = glass.edge,
                        start = Offset.Zero,
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            } else {
                Modifier
            },
        )
}

/** Accent feature panel: glass with a primary-line border when on, solid when off. */
@Composable
fun Modifier.accentPanel(
    shape: Shape = RoundedCornerShape(12.dp),
): Modifier {
    val colors = LocalLetheColors.current
    val glassOn = LocalGlassEnabled.current
    return if (glassOn) {
        glassPanel(shape = shape, borderColor = colors.primaryLine)
    } else {
        this
            .clip(shape)
            .background(colors.primarySurface, shape)
            .border(1.dp, colors.primaryLine, shape)
    }
}

/** Field or segmented track: sub fill with sheen and edge, no blur. */
@Composable
fun Modifier.glassField(
    shape: Shape = RoundedCornerShape(10.dp),
    borderColor: Color? = null,
    showBorder: Boolean = true,
): Modifier {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val border = borderColor ?: colors.outlineVariant
    val sheen = Brush.linearGradient(
        colorStops = arrayOf(0f to glass.sheenSub, 0.52f to Color.Transparent),
    )
    return this
        .clip(shape)
        .background(if (glassOn) glass.panelSub else colors.surface1, shape)
        .then(if (glassOn) Modifier.background(sheen, shape) else Modifier)
        .then(
            if (showBorder) {
                Modifier.border(1.dp, if (glassOn) border else colors.outlineVariant, shape)
            } else {
                Modifier
            },
        )
        .then(
            if (glassOn) {
                Modifier.drawWithContent {
                    drawContent()
                    drawLine(
                        color = glass.edge,
                        start = Offset.Zero,
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            } else {
                Modifier
            },
        )
}

/** Control tint: chips, tonal buttons, badges and icon tiles. No blur. */
@Composable
fun Modifier.glassTint(
    shape: Shape = RoundedCornerShape(6.dp),
    showBorder: Boolean = false,
): Modifier {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val sheen = Brush.linearGradient(
        colorStops = arrayOf(
            0f to glass.controlSheen,
            0.42f to glass.controlSheenSoft,
            0.72f to Color.Transparent,
        ),
    )
    return this
        .clip(shape)
        .background(if (glassOn) glass.tint else colors.surface3, shape)
        .then(if (glassOn) Modifier.background(sheen, shape) else Modifier)
        .then(
            if (showBorder) {
                Modifier.border(1.dp, colors.outlineVariant, shape)
            } else {
                Modifier
            },
        )
        .then(
            if (glassOn) {
                Modifier.drawWithContent {
                    drawContent()
                    drawLine(
                        color = glass.controlEdge,
                        start = Offset.Zero,
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawLine(
                        color = glass.controlShade,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            } else {
                Modifier
            },
        )
}

/**
 * Floating shared chrome stack (top bar + section tabs, or bottom bars).
 * In glass-on only the divider between stacked bars remains; the last bar has
 * no border. Off/fallback restores opaque chrome and the bottom hairline.
 */
@Composable
fun GlassChromeStack(
    modifier: Modifier = Modifier,
    fadeBottomEdge: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val haze = LocalHazeState.current
    val canBlur = glassOn && haze != null
    val sheen = Brush.linearGradient(
        colorStops = arrayOf(0f to glass.sheen, 0.46f to Color.Transparent),
    )
    val base = modifier
        .then(
            if (glassOn) {
                Modifier.shadow(
                    elevation = glass.chromeLift,
                    shape = RectangleShape,
                    clip = false,
                    ambientColor = glass.shadow,
                    spotColor = glass.shadow,
                )
            } else {
                Modifier
            },
        )
        .clip(RectangleShape)
        .then(
            if (canBlur) {
                hazeModifier(
                    tintColor = glass.chrome,
                    fallbackColor = colors.surface2,
                    mask = if (fadeBottomEdge) ChromeBottomFade else null,
                )
            } else if (glassOn) {
                if (fadeBottomEdge) {
                    Modifier.background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to glass.chrome,
                                0.85f to glass.chrome,
                                1f to Color.Transparent,
                            ),
                        ),
                    )
                } else {
                    Modifier.background(glass.chrome)
                }
            } else {
                Modifier.background(colors.surface2)
            },
        )
        .then(if (glassOn) Modifier.background(sheen) else Modifier)
        .then(
            if (!glassOn) {
                Modifier.drawWithContent {
                    drawContent()
                    drawLine(
                        color = colors.outlineSoft,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            } else {
                Modifier
            },
        )
    Column(modifier = base, content = content)
}

/** Marks a screen's scrolling viewport as a Haze source so chrome can frost it. */
@Composable
fun Modifier.hazeContentSource(): Modifier {
    val glassOn = LocalGlassEnabled.current
    val haze = LocalHazeState.current
    return if (glassOn && haze != null) {
        hazeSource(haze, zIndex = 1f)
    } else {
        this
    }
}

/** Transparent when glass is on so the quiet field shows; opaque when off. */
@Composable
fun Modifier.screenBackground(): Modifier {
    val glassOn = LocalGlassEnabled.current
    val colors = LocalLetheColors.current
    return if (glassOn) this else background(colors.background)
}

private fun createNoiseBrush(): ShaderBrush {
    val size = 160
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(size * size)
    val random = Random(0x1E7EL)
    for (index in pixels.indices) {
        val value = random.nextInt(256)
        pixels[index] = (0xFF shl 24) or (value shl 16) or (value shl 8) or value
    }
    bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
    return ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

/** One quiet field behind the whole shell: centered cool pool, vignette, grain. */
@Composable
fun QuietField(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val noise = remember { createNoiseBrush() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (hazeState != null) {
                    Modifier.hazeSource(hazeState, zIndex = 0f)
                } else {
                    Modifier
                },
            )
            .drawBehind {
                drawRect(colors.background)
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to glass.poolA,
                            0.52f to glass.poolB,
                            0.78f to Color.Transparent,
                        ),
                        center = Offset(size.width * 0.50f, size.height * 0.46f),
                        radius = size.height * 0.62f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1f to glass.vignette,
                        ),
                        center = Offset(size.width * 0.50f, size.height * 0.46f),
                        radius = maxOf(size.width, size.height) * 0.75f,
                    ),
                )
                drawRect(brush = noise, alpha = glass.noiseAlpha)
            },
    )
}
