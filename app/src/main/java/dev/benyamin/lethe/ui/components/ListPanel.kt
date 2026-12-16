package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
