package dev.benyamin.lethe.ui.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.ui.components.ArtworkImage
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/**
 * Playlist cover built from the first album covers in the list. One cover
 * fills the tile, two split it, and three or four form a grid.
 */
@Composable
fun PlaylistCover(
    artworkHashes: List<String>,
    title: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
) {
    val hashes = remember(artworkHashes) {
        artworkHashes.filter { hash -> hash.isNotBlank() }.distinct().take(MAX_TILES)
    }
    if (hashes.isEmpty()) {
        ArtworkImage(
            artworkHash = null,
            title = title,
            artist = "",
            modifier = modifier,
            shape = shape,
        )
        return
    }

    val colors = LocalLetheColors.current

    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.surface3)
            .border(1.dp, colors.outlineVariant, shape)
            .testTag("playlist-cover"),
    ) {
        when (hashes.size) {
            1 -> CoverTile(hashes[0], title, Modifier.fillMaxSize())
            2 -> Row(modifier = Modifier.fillMaxSize()) {
                CoverTile(
                    hash = hashes[0],
                    title = title,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                CoverTile(
                    hash = hashes[1],
                    title = title,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
            else -> Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    CoverTile(
                        hash = hashes[0],
                        title = title,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    CoverTile(
                        hash = hashes[1],
                        title = title,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    CoverTile(
                        hash = hashes[2],
                        title = title,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    if (hashes.size == 4) {
                        CoverTile(
                            hash = hashes[3],
                            title = title,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverTile(hash: String, title: String, modifier: Modifier) {
    ArtworkImage(
        artworkHash = hash,
        title = title,
        artist = "",
        modifier = modifier,
        shape = RectangleShape,
        showBorder = false,
    )
}

private const val MAX_TILES = 4
