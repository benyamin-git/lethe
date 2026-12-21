package dev.benyamin.lethe.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/** One CSS box-shadow lift layer: `0 offset-y blur spread` black at [alpha]. */
@Immutable
data class GlassLift(
    val offsetY: Dp,
    val blur: Dp,
    val spread: Dp = 0.dp,
    val alpha: Float,
)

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
    val lift: GlassLift,
    val chromeLift: List<GlassLift>,
    val subLift: GlassLift,
    val blur: Dp,
    val poolA: Color,
    val poolB: Color,
    val vignette: Color,
    val noiseAlpha: Float,
)

/** Shared modal scrim alpha: ClyTrade's `bg-scrim/50` for sheets and dialogs. */
const val GlassScrimAlpha: Float = 0.50f

enum class GlassPanelFill { Panel, Sheet, Menu }

private fun color(hex: Int): Color = Color(hex.toLong())
private fun color(hex: Long): Color = Color(hex)

private fun accentPool(mode: ThemeMode, accent: Accent): Pair<Color, Color> {
    val primary = letheColors(mode, accent).primary
    return when (mode) {
        ThemeMode.Light, ThemeMode.System ->
            primary.copy(alpha = 0.32f) to primary.copy(alpha = 0.15f)
        ThemeMode.Dark ->
            primary.copy(alpha = 0.141f) to primary.copy(alpha = 0.05f)
        ThemeMode.Oled ->
            primary.copy(alpha = 0.09f) to primary.copy(alpha = 0.032f)
    }
}

fun glassFor(mode: ThemeMode, accent: Accent = Accent.Blue): LetheGlass {
    val (poolColorA, poolColorB) = accentPool(mode, accent)
    return when (mode) {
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
            shadow = Color.Black,
            lift = GlassLift(offsetY = 14.dp, blur = 36.dp, alpha = 0.07f),
            subLift = GlassLift(offsetY = 2.dp, blur = 10.dp, alpha = 0.12f),
            chromeLift = listOf(
                GlassLift(offsetY = 8.dp, blur = 20.dp, spread = (-6).dp, alpha = 0.16f),
                GlassLift(offsetY = 2.dp, blur = 6.dp, alpha = 0.04f),
            ),
            blur = 9.dp,
            poolA = poolColorA,
            poolB = poolColorB,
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
            shadow = Color.Black,
            lift = GlassLift(offsetY = 14.dp, blur = 36.dp, alpha = 0.22f),
            subLift = GlassLift(offsetY = 2.dp, blur = 10.dp, alpha = 0.12f),
            chromeLift = listOf(
                GlassLift(offsetY = 10.dp, blur = 24.dp, spread = (-8).dp, alpha = 0.50f),
                GlassLift(offsetY = 2.dp, blur = 8.dp, alpha = 0.24f),
            ),
            blur = 9.dp,
            poolA = poolColorA,
            poolB = poolColorB,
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
            shadow = Color.Black,
            lift = GlassLift(offsetY = 14.dp, blur = 36.dp, alpha = 0.22f),
            subLift = GlassLift(offsetY = 2.dp, blur = 10.dp, alpha = 0.12f),
            chromeLift = listOf(
                GlassLift(offsetY = 8.dp, blur = 20.dp, spread = (-6).dp, alpha = 0.35f),
                GlassLift(offsetY = 2.dp, blur = 6.dp, alpha = 0.18f),
            ),
            blur = 9.dp,
            poolA = poolColorA,
            poolB = poolColorB,
            vignette = color(0x73000000),
            noiseAlpha = 0.03f,
        )
    }
}

val LocalLetheGlass = staticCompositionLocalOf { glassFor(ThemeMode.Light) }

/** Whether the user picked glass surfaces in Appearance settings. */
val LocalGlassEnabled = staticCompositionLocalOf { true }

/** Shared backdrop captured for glass surfaces on the current shell. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

@Composable
fun glassScrimColor(): Color =
    LocalLetheColors.current.scrim.copy(alpha = GlassScrimAlpha)

/** Control borders: outline-variant in glass-on, theme outline in glass-off. */
@Composable
fun controlOutlineColor(): Color {
    val colors = LocalLetheColors.current
    return if (LocalGlassEnabled.current) colors.outlineVariant else colors.outline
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
        unfocusedBorderColor = controlOutlineColor(),
        cursorColor = colors.primary,
        focusedTextColor = colors.onSurface,
        unfocusedTextColor = colors.onSurface,
    )
}

@Composable
private fun hazeModifier(
    tintColor: Color,
    fallbackColor: Color,
    dimBackdrop: Boolean = false,
): Modifier {
    val glassOn = LocalGlassEnabled.current
    val haze = LocalHazeState.current
    val glass = LocalLetheGlass.current
    if (!glassOn || haze == null) return Modifier
    return Modifier.hazeEffect(state = haze) {
        blurRadius = glass.blur
        tints = buildList {
            if (dimBackdrop) add(HazeTint(Color.Black.copy(alpha = GlassScrimAlpha)))
            add(HazeTint(tintColor))
        }
        backgroundColor = Color.Transparent
        noiseFactor = 0f
        fallbackTint = HazeTint(fallbackColor.copy(alpha = 0.96f))
    }
}

private class SheenBrush(
    private val colors: List<Color>,
    private val stops: List<Float>,
    private val angleDegrees: Float = 160f,
) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val radians = angleDegrees * (PI / 180.0)
        val dx = sin(radians).toFloat()
        val dy = -cos(radians).toFloat()
        val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        return LinearGradientShader(
            from = Offset(center.x - dx * half, center.y - dy * half),
            to = Offset(center.x + dx * half, center.y + dy * half),
            colors = colors,
            colorStops = stops,
            tileMode = TileMode.Clamp,
        )
    }

    override fun equals(other: Any?): Boolean =
        other is SheenBrush &&
            colors == other.colors &&
            stops == other.stops &&
            angleDegrees == other.angleDegrees

    override fun hashCode(): Int {
        var result = colors.hashCode()
        result = 31 * result + stops.hashCode()
        result = 31 * result + angleDegrees.hashCode()
        return result
    }
}

private fun panelSheen(glass: LetheGlass): ShaderBrush = SheenBrush(
    colors = listOf(glass.sheen, Color.Transparent, Color.Transparent),
    stops = listOf(0f, 0.46f, 1f),
)

private fun subSheen(glass: LetheGlass): ShaderBrush = SheenBrush(
    colors = listOf(glass.sheenSub, Color.Transparent, Color.Transparent),
    stops = listOf(0f, 0.52f, 1f),
)

internal fun subSheenBrush(glass: LetheGlass): ShaderBrush = subSheen(glass)

private fun tintSheen(glass: LetheGlass): ShaderBrush = SheenBrush(
    colors = listOf(
        glass.controlSheen,
        glass.controlSheenSoft,
        Color.Transparent,
        Color.Transparent,
    ),
    stops = listOf(0f, 0.42f, 0.72f, 1f),
)

private fun fillOn(glass: LetheGlass, fill: GlassPanelFill): Color {
    val base = when (fill) {
        GlassPanelFill.Panel -> glass.panel
        GlassPanelFill.Sheet -> glass.sheet
        GlassPanelFill.Menu -> glass.menu
    }
    // Menus float over dense text; double-layer the menu fill so bright
    // content never ghosts through the popup (matching Kumiho/ClyTrade).
    return if (fill == GlassPanelFill.Menu) {
        base.copy(alpha = 1f - (1f - base.alpha) * (1f - base.alpha))
    } else {
        base
    }
}

private fun fillOff(colors: LetheColors, fill: GlassPanelFill): Color = when (fill) {
    GlassPanelFill.Panel -> colors.surface2
    GlassPanelFill.Sheet -> colors.surface4
    GlassPanelFill.Menu -> colors.surface3
}

private data class SpreadGlassShape(
    private val base: Shape,
    private val spread: Dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val spreadPx = with(density) { spread.toPx() }
        if (spreadPx == 0f) return base.createOutline(size, layoutDirection, density)
        return when (val outline = base.createOutline(size, layoutDirection, density)) {
            is Outline.Rectangle -> {
                val rect = outline.rect
                val left = rect.left - spreadPx
                val top = rect.top - spreadPx
                val right = max(left, rect.right + spreadPx)
                val bottom = max(top, rect.bottom + spreadPx)
                Outline.Rectangle(Rect(left, top, right, bottom))
            }
            is Outline.Rounded -> {
                val round = outline.roundRect
                val left = round.left - spreadPx
                val top = round.top - spreadPx
                val right = max(left, round.right + spreadPx)
                val bottom = max(top, round.bottom + spreadPx)
                fun spreadCorner(corner: CornerRadius) = CornerRadius(
                    (corner.x + spreadPx).coerceAtLeast(0f),
                    (corner.y + spreadPx).coerceAtLeast(0f),
                )
                Outline.Rounded(
                    RoundRect(
                        left = left,
                        top = top,
                        right = right,
                        bottom = bottom,
                        topLeftCornerRadius = spreadCorner(round.topLeftCornerRadius),
                        topRightCornerRadius = spreadCorner(round.topRightCornerRadius),
                        bottomRightCornerRadius = spreadCorner(round.bottomRightCornerRadius),
                        bottomLeftCornerRadius = spreadCorner(round.bottomLeftCornerRadius),
                    ),
                )
            }
            is Outline.Generic -> outline
        }
    }
}

private fun cssShadowMaskRadiusPx(blur: Dp, density: Density): Float {
    if (blur.value <= 0f) return 0f
    val blurPx = with(density) { blur.toPx() }
    return ((blurPx / 2f - 0.5f) / 0.57735026f).coerceAtLeast(0f)
}

private fun Outline.toAndroidPath(): android.graphics.Path = when (this) {
    is Outline.Rectangle -> android.graphics.Path().apply {
        addRect(rect.left, rect.top, rect.right, rect.bottom, android.graphics.Path.Direction.CW)
    }
    is Outline.Rounded -> android.graphics.Path().apply {
        val round = roundRect
        addRoundRect(
            android.graphics.RectF(round.left, round.top, round.right, round.bottom),
            floatArrayOf(
                round.topLeftCornerRadius.x,
                round.topLeftCornerRadius.y,
                round.topRightCornerRadius.x,
                round.topRightCornerRadius.y,
                round.bottomRightCornerRadius.x,
                round.bottomRightCornerRadius.y,
                round.bottomLeftCornerRadius.x,
                round.bottomLeftCornerRadius.y,
            ),
            android.graphics.Path.Direction.CW,
        )
    }
    is Outline.Generic -> android.graphics.Path(path.asAndroidPath())
}

private data class GlassShadowLayer(
    val image: ImageBitmap,
    val left: Int,
    val top: Int,
    val alpha: Float,
)

private fun buildGlassShadowLayer(
    shape: Shape,
    surfacePath: android.graphics.Path,
    lift: GlassLift,
    shadowAlpha: Float,
    size: Size,
    layoutDirection: LayoutDirection,
    density: Density,
): GlassShadowLayer? {
    val alpha = (lift.alpha * shadowAlpha).coerceIn(0f, 1f)
    if (alpha <= 0f || size.width <= 0f || size.height <= 0f) return null
    val outline = SpreadGlassShape(shape, lift.spread)
        .createOutline(size, layoutDirection, density)
    val maskRadiusPx = cssShadowMaskRadiusPx(lift.blur, density)
    val blurPad = if (maskRadiusPx > 0f) maskRadiusPx * 2f + 1f else 1f
    val offsetYPx = with(density) { lift.offsetY.toPx() }
    val bounds = outline.bounds
    val left = floor(bounds.left - blurPad).toInt()
    val top = floor(bounds.top + offsetYPx - blurPad).toInt()
    val right = ceil(bounds.right + blurPad).toInt()
    val bottom = ceil(bounds.bottom + offsetYPx + blurPad).toInt()
    val width = right - left
    val height = bottom - top
    if (width <= 0 || height <= 0) return null

    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
    val canvas = android.graphics.Canvas(bitmap)
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        style = Paint.Style.FILL
        if (maskRadiusPx > 0f) {
            maskFilter = BlurMaskFilter(maskRadiusPx, BlurMaskFilter.Blur.NORMAL)
        }
    }
    val shadowPath = outline.toAndroidPath()
    canvas.save()
    canvas.translate(-left.toFloat(), -top.toFloat() + offsetYPx)
    canvas.drawPath(shadowPath, shadowPaint)
    canvas.restore()

    val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    canvas.save()
    canvas.translate(-left.toFloat(), -top.toFloat())
    canvas.drawPath(surfacePath, clearPaint)
    canvas.restore()
    return GlassShadowLayer(
        image = bitmap.asImageBitmap(),
        left = left,
        top = top,
        alpha = alpha,
    )
}

private fun Modifier.exteriorGlassLift(
    shape: Shape,
    lifts: List<GlassLift>,
    shadowColor: Color,
): Modifier {
    if (lifts.isEmpty()) return this
    return drawWithCache {
        if (size.width <= 0f || size.height <= 0f) {
            return@drawWithCache onDrawBehind {}
        }
        val density: Density = this
        val surfacePath = shape
            .createOutline(size, layoutDirection, density)
            .toAndroidPath()
        val tint = ColorFilter.tint(shadowColor.copy(alpha = 1f))
        val layers = lifts.asReversed().mapNotNull { lift ->
            buildGlassShadowLayer(
                shape = shape,
                surfacePath = surfacePath,
                lift = lift,
                shadowAlpha = shadowColor.alpha,
                size = size,
                layoutDirection = layoutDirection,
                density = density,
            )
        }
        onDrawBehind {
            layers.forEach { layer ->
                drawImage(
                    image = layer.image,
                    topLeft = Offset(layer.left.toFloat(), layer.top.toFloat()),
                    alpha = layer.alpha,
                    colorFilter = tint,
                )
            }
        }
    }
}

private fun DrawScope.drawLitTopEdge(color: Color) {
    val stroke = 1.dp.toPx()
    val edgeInset = stroke + stroke / 2f
    drawLine(
        color = color,
        start = Offset(0f, edgeInset),
        end = Offset(size.width, edgeInset),
        strokeWidth = stroke,
    )
}

/** Panel tier: the one blur tier, with fill, sheen, hairline, lit top edge and lift. */
@Composable
fun Modifier.glassPanel(
    shape: Shape = RoundedCornerShape(12.dp),
    borderColor: Color? = null,
    litTopEdge: Boolean = true,
    fill: GlassPanelFill = GlassPanelFill.Panel,
): Modifier {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val haze = LocalHazeState.current
    val canBlur = glassOn && haze != null
    val border = borderColor ?: colors.outlineVariant
    val onFill = fillOn(glass, fill)
    val offFill = fillOff(colors, fill)
    return this
        .then(
            if (glassOn) {
                Modifier.exteriorGlassLift(shape, listOf(glass.lift), glass.shadow)
            } else {
                Modifier
            },
        )
        .clip(shape)
        .then(
            if (canBlur) {
                hazeModifier(
                    tintColor = onFill,
                    fallbackColor = offFill,
                    dimBackdrop = fill == GlassPanelFill.Sheet,
                )
            } else if (glassOn) {
                Modifier.background(onFill, shape)
            } else {
                Modifier.background(offFill, shape)
            },
        )
        .then(if (glassOn) Modifier.background(panelSheen(glass), shape) else Modifier)
        .border(1.dp, if (glassOn) border else colors.outlineVariant, shape)
        .then(
            if (glassOn && litTopEdge) {
                Modifier.drawWithContent {
                    drawContent()
                    drawLitTopEdge(glass.edge)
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
    return this
        .then(
            if (glassOn) {
                Modifier.exteriorGlassLift(shape, listOf(glass.subLift), glass.shadow)
            } else {
                Modifier
            },
        )
        .clip(shape)
        .background(if (glassOn) glass.panelSub else colors.surface2, shape)
        .then(if (glassOn) Modifier.background(subSheen(glass), shape) else Modifier)
        .border(1.dp, if (glassOn) border else colors.outlineVariant, shape)
        .then(
            if (glassOn && litTopEdge) {
                Modifier.drawWithContent {
                    drawContent()
                    drawLitTopEdge(glass.edge)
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

@Composable
private fun Modifier.glassControlSurface(
    shape: Shape,
    borderColor: Color?,
    showBorder: Boolean,
    offFill: Color,
    litTopEdge: Boolean,
): Modifier {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val border = borderColor ?: controlOutlineColor()
    return this
        .then(
            if (glassOn) {
                Modifier.exteriorGlassLift(shape, listOf(glass.subLift), glass.shadow)
            } else {
                Modifier
            },
        )
        .clip(shape)
        .background(if (glassOn) glass.panelSub else offFill, shape)
        .then(if (glassOn) Modifier.background(subSheen(glass), shape) else Modifier)
        .then(
            if (showBorder) {
                Modifier.border(1.dp, if (glassOn) border else controlOutlineColor(), shape)
            } else {
                Modifier
            },
        )
        .then(
            if (glassOn && litTopEdge) {
                Modifier.drawWithContent {
                    drawContent()
                    drawLitTopEdge(glass.edge)
                }
            } else {
                Modifier
            },
        )
}

/** Field: sub fill with sheen and edge, no blur. The field paints its own border. */
@Composable
fun Modifier.glassField(
    shape: Shape = RoundedCornerShape(6.dp),
    borderColor: Color? = null,
    showBorder: Boolean = false,
): Modifier {
    val colors = LocalLetheColors.current
    return glassControlSurface(
        shape = shape,
        borderColor = borderColor,
        showBorder = showBorder,
        offFill = colors.surface1,
        litTopEdge = true,
    )
}

/** Segmented track: field fill with the control outline hairline. */
@Composable
fun Modifier.glassTrack(
    shape: Shape = RoundedCornerShape(8.dp),
    borderColor: Color? = null,
    showBorder: Boolean = true,
): Modifier {
    val colors = LocalLetheColors.current
    return glassControlSurface(
        shape = shape,
        borderColor = borderColor,
        showBorder = showBorder,
        offFill = colors.surface3,
        litTopEdge = true,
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
    return this
        .clip(shape)
        .background(if (glassOn) glass.tint else colors.surface3, shape)
        .then(if (glassOn) Modifier.background(tintSheen(glass), shape) else Modifier)
        .then(
            if (showBorder) {
                Modifier.border(1.dp, controlOutlineColor(), shape)
            } else {
                Modifier
            },
        )
        .then(
            if (glassOn) {
                Modifier.drawWithContent {
                    drawContent()
                    val stroke = 1.dp.toPx()
                    val edgeInset = stroke + stroke / 2f
                    drawLine(
                        color = glass.controlEdge,
                        start = Offset(0f, edgeInset),
                        end = Offset(size.width, edgeInset),
                        strokeWidth = stroke,
                    )
                    drawLine(
                        color = glass.controlShade,
                        start = Offset(0f, size.height - edgeInset),
                        end = Offset(size.width, size.height - edgeInset),
                        strokeWidth = stroke,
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
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val glassOn = LocalGlassEnabled.current
    val haze = LocalHazeState.current
    val canBlur = glassOn && haze != null
    val base = modifier
        .then(
            if (glassOn) {
                Modifier.exteriorGlassLift(RectangleShape, glass.chromeLift, glass.shadow)
            } else {
                Modifier
            },
        )
        .clip(RectangleShape)
        .then(
            if (canBlur) {
                hazeModifier(tintColor = glass.chrome, fallbackColor = colors.surface2)
            } else if (glassOn) {
                Modifier.background(glass.chrome)
            } else {
                Modifier.background(colors.surface2)
            },
        )
        .then(if (glassOn) Modifier.background(panelSheen(glass)) else Modifier)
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

/** ClyTrade's `background-size: 160px 160px` grain tile, in dp. */
private val GrainTileSize: Dp = 160.dp

private fun grainBrush(context: Context, tilePx: Int): ShaderBrush? {
    val source = BitmapFactory.decodeResource(
        context.resources,
        R.drawable.glass_grain,
        BitmapFactory.Options().apply { inScaled = false },
    ) ?: return null
    val tile = if (source.width == tilePx && source.height == tilePx) {
        source
    } else {
        Bitmap.createScaledBitmap(source, tilePx, tilePx, true).also {
            if (it !== source) source.recycle()
        }
    }
    return ShaderBrush(
        ImageShader(
            image = tile.asImageBitmap(),
            tileModeX = TileMode.Repeated,
            tileModeY = TileMode.Repeated,
        ),
    )
}

/** One quiet field behind the whole shell: centered accent pool, vignette, grain. */
@Composable
fun QuietField(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val colors = LocalLetheColors.current
    val glass = LocalLetheGlass.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val tilePx = with(density) { GrainTileSize.roundToPx() }.coerceAtLeast(1)
    val grain = remember(context, tilePx) { grainBrush(context, tilePx) }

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
                grain?.let { drawRect(brush = it, alpha = glass.noiseAlpha) }
            },
    )
}
