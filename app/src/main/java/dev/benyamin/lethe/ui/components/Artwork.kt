package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Square artwork with a generated Quiet Current fallback when the track has no
 * embedded cover. The fallback scales down for the 40dp mini-player slot.
 */
@Composable
fun Artwork(
    artworkHash: String?,
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    tileColor: Color? = null,
    borderColor: Color? = null,
) {
    ArtworkImage(
        artworkHash = artworkHash,
        title = title,
        artist = artist,
        modifier = modifier,
        shape = shape,
        tileColor = tileColor,
        borderColor = borderColor,
    )
}
