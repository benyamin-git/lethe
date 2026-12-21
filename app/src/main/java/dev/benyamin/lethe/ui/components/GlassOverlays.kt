package dev.benyamin.lethe.ui.components

import android.content.Context
import android.content.res.Configuration
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.GlassPanelFill
import dev.benyamin.lethe.ui.theme.GlassScrimAlpha
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassPanel
import dev.benyamin.lethe.ui.theme.glassScrimColor

private val SheetShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
private val DialogShape = RoundedCornerShape(16.dp)
private val MenuShape = RoundedCornerShape(12.dp)
private val MenuAnchorGap = 8.dp
private val MenuWindowMargin = 8.dp

/**
 * Platform locals captured outside an overlay window. Compose dialogs, sheets
 * and popups compose in their own window and reset these locals to the
 * Activity's, so overlays re-provide them inside their content.
 */
private data class OverlayLocals(
    val context: Context,
    val configuration: Configuration,
    val layoutDirection: LayoutDirection,
)

@Composable
private fun rememberOverlayLocals(): OverlayLocals {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val layoutDirection = LocalLayoutDirection.current
    return remember(context, configuration, layoutDirection) {
        OverlayLocals(context, configuration, layoutDirection)
    }
}

@Composable
private fun ProvideOverlayLocals(locals: OverlayLocals, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalContext provides locals.context,
        LocalConfiguration provides locals.configuration,
        LocalLayoutDirection provides locals.layoutDirection,
        content = content,
    )
}

/**
 * A modal sheet with the glass-sheet plate: one blur of the screen behind the
 * dialog window, the denser sheet fill, 160deg sheen, hairline, top edge and
 * lift, plus the 36×4 handle inside the same plate.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LetheModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    shape: Shape = SheetShape,
    content: @Composable ColumnScope.() -> Unit,
) {
    val overlayLocals = rememberOverlayLocals()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        containerColor = Color.Transparent,
        contentColor = LocalLetheColors.current.onSurface,
        tonalElevation = 0.dp,
        scrimColor = glassScrimColor(),
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        ProvideOverlayLocals(overlayLocals) {
            GlassSheetBody(shape = shape, content = content)
        }
    }
}

@Composable
private fun GlassSheetBody(
    shape: Shape,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalLetheColors.current
    val handleDescription = stringResource(R.string.sheet_drag_handle)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(shape = shape, fill = GlassPanelFill.Sheet),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(vertical = 22.dp)
                .size(width = 36.dp, height = 4.dp)
                .clip(CircleShape)
                .background(colors.outlineVariant)
                .semantics { contentDescription = handleDescription },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            content = content,
        )
    }
}

/**
 * A glass prompt dialog: a sheet-tier plate over the app's 50% modal scrim.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LetheAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    titleContentColor: Color = LocalLetheColors.current.onSurface,
    textContentColor: Color = LocalLetheColors.current.textSecondary,
    properties: DialogProperties = DialogProperties(),
) {
    val overlayLocals = rememberOverlayLocals()
    BasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.glassPanel(shape = DialogShape, fill = GlassPanelFill.Sheet),
        properties = properties,
    ) {
        ProvideOverlayLocals(overlayLocals) {
            AlertDialogPlate(
                confirmButton = confirmButton,
                dismissButton = dismissButton,
                icon = icon,
                title = title,
                text = text,
                titleContentColor = titleContentColor,
                textContentColor = textContentColor,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertDialogPlate(
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?,
    icon: (@Composable () -> Unit)?,
    title: (@Composable () -> Unit)?,
    text: (@Composable () -> Unit)?,
    titleContentColor: Color,
    textContentColor: Color,
) {
    val colors = LocalLetheColors.current
    DialogScrim()
    Surface(shape = DialogShape, color = Color.Transparent, tonalElevation = 0.dp) {
        Column(modifier = Modifier.padding(24.dp)) {
            if (icon != null) {
                CompositionLocalProvider(LocalContentColor provides colors.secondary) {
                    Box(
                        modifier = Modifier
                            .padding(bottom = 16.dp)
                            .align(Alignment.CenterHorizontally),
                    ) {
                        icon()
                    }
                }
            }
            if (title != null) {
                CompositionLocalProvider(
                    LocalContentColor provides titleContentColor,
                    LocalTextStyle provides MaterialTheme.typography.headlineSmall,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(bottom = 16.dp)
                            .align(
                                if (icon == null) Alignment.Start else Alignment.CenterHorizontally,
                            ),
                    ) {
                        title()
                    }
                }
            }
            if (text != null) {
                CompositionLocalProvider(
                    LocalContentColor provides textContentColor,
                    LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(bottom = 24.dp)
                            .align(Alignment.Start),
                    ) {
                        text()
                    }
                }
            }
            Box(modifier = Modifier.align(Alignment.End)) {
                CompositionLocalProvider(
                    LocalContentColor provides colors.primary,
                    LocalTextStyle provides MaterialTheme.typography.labelLarge,
                ) {
                    AlertDialogButtons(
                        confirmButton = confirmButton,
                        dismissButton = dismissButton,
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogScrim() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(GlassScrimAlpha)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertDialogButtons(
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?,
) {
    val direction = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides direction.flip()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                confirmButton()
                dismissButton?.invoke()
            }
        }
    }
}

private fun LayoutDirection.flip(): LayoutDirection = when (this) {
    LayoutDirection.Ltr -> LayoutDirection.Rtl
    LayoutDirection.Rtl -> LayoutDirection.Ltr
}

/**
 * A menu popover: the panel blur with the denser glass-menu fill. It uses its
 * own popup instead of Material's DropdownMenu so the surface has no vertical
 * inset (selected rows reach the top and bottom edges) and floats one anchor
 * gap below the trigger instead of touching the toolbar.
 */
@Composable
fun LetheDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    val overlayLocals = rememberOverlayLocals()
    val density = LocalDensity.current
    val positionProvider = remember(offset, density) {
        LetheMenuPositionProvider(offset, density)
    }
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        ProvideOverlayLocals(overlayLocals) {
            Surface(
                modifier = modifier.glassPanel(shape = MenuShape, fill = GlassPanelFill.Menu),
                shape = MenuShape,
                color = Color.Transparent,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier
                        .width(IntrinsicSize.Max)
                        .verticalScroll(rememberScrollState()),
                    content = content,
                )
            }
        }
    }
}

private class LetheMenuPositionProvider(
    private val offset: DpOffset,
    private val density: Density,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = with(density) {
        menuPopupPosition(
            anchor = anchorBounds,
            window = windowSize,
            content = popupContentSize,
            layoutDirection = layoutDirection,
            xOffset = offset.x.roundToPx(),
            yOffset = offset.y.roundToPx(),
            gap = MenuAnchorGap.roundToPx(),
            margin = MenuWindowMargin.roundToPx(),
        )
    }
}

/**
 * Places a popover under its anchor, start-aligned and mirrored for RTL; falls
 * back to end-alignment near a screen edge, then to opening above and window
 * clamping when the menu cannot fit below.
 */
internal fun menuPopupPosition(
    anchor: IntRect,
    window: IntSize,
    content: IntSize,
    layoutDirection: LayoutDirection,
    xOffset: Int = 0,
    yOffset: Int = 0,
    gap: Int = 0,
    margin: Int = 0,
): IntOffset {
    val maxX = (window.width - content.width - margin).coerceAtLeast(0)
    val startX = if (layoutDirection == LayoutDirection.Ltr) {
        anchor.left + xOffset
    } else {
        anchor.right - content.width - xOffset
    }
    val endX = if (layoutDirection == LayoutDirection.Ltr) {
        anchor.right - content.width + xOffset
    } else {
        anchor.left + xOffset
    }
    val x = when {
        startX in 0..maxX -> startX
        endX in 0..maxX -> endX
        layoutDirection == LayoutDirection.Ltr ->
            if (anchor.center.x < window.width / 2) 0 else maxX
        else ->
            if (anchor.center.x >= window.width / 2) maxX else 0
    }
    val maxY = (window.height - content.height).coerceAtLeast(0)
    val minY = margin.coerceAtMost(maxY)
    val below = anchor.bottom + gap + yOffset
    val above = anchor.top - gap - content.height - yOffset
    val y = when {
        below + content.height <= window.height - margin -> below
        above >= margin -> above
        else -> below.coerceIn(minY, maxY)
    }
    return IntOffset(x, y)
}
