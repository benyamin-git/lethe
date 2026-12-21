package dev.benyamin.lethe.ui.components

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.GlassPanelFill
import dev.benyamin.lethe.ui.theme.GlassScrimAlpha
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassPanel
import dev.benyamin.lethe.ui.theme.glassScrimColor

private val SheetShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
private val DialogShape = RoundedCornerShape(16.dp)
private val MenuShape = RoundedCornerShape(12.dp)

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
    val colors = LocalLetheColors.current
    val scrim = glassScrimColor()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        containerColor = Color.Transparent,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        scrimColor = scrim,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        GlassSheetBody(shape = shape, content = content)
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
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
    val colors = LocalLetheColors.current
    BasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.glassPanel(shape = DialogShape, fill = GlassPanelFill.Sheet),
        properties = properties,
    ) {
        DialogScrim()
        Column(modifier = Modifier.padding(24.dp)) {
            if (icon != null) {
                CompositionLocalProvider(LocalContentColor provides colors.primary) {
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

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AlertDialogButtons(
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        confirmButton()
        dismissButton?.invoke()
    }
}

/** A menu popover: the panel blur with the denser glass-menu fill. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LetheDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier.glassPanel(shape = MenuShape, fill = GlassPanelFill.Menu).then(modifier),
        shape = MenuShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = null,
        content = content,
    )
}
