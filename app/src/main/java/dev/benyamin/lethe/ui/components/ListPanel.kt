package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.ui.theme.GlassSurface
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/** One grouped panel for homogeneous rows such as tracks, playlists or artists. */
@Composable
fun ListPanel(
    modifier: Modifier = Modifier,
    glass: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)

    if (glass) {
        GlassSurface(modifier = modifier, shape = shape, solidColor = colors.surface2) {
            content()
        }
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.outlineVariant, shape),
            content = content,
        )
    }
}
