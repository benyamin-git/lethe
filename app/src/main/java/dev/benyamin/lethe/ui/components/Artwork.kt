package dev.benyamin.lethe.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.benyamin.lethe.data.library.LibraryPaths
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
) {
    val context = LocalContext.current
    val colors = LocalLetheColors.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, artworkHash) {
        value = artworkHash?.let { hash ->
            withContext(Dispatchers.IO) { decodeArtwork(context, hash) }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(colors.surface3)
            .border(1.dp, colors.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        val width = maxWidth
        val letterSize = (width.value * 0.11f + 8f).coerceIn(12f, 40f).sp
        val labelSize = (width.value * 0.045f).coerceIn(7f, 12f).sp
        val ruleWidth = (width * 0.28f).coerceIn(20.dp, 64.dp)
        val showLabel = width >= 280.dp
        val showRule = width >= 200.dp

        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    style = MaterialTheme.typography.displayLarge,
                    fontSize = letterSize,
                    lineHeight = letterSize * 1.15f,
                    color = colors.primary,
                    textAlign = TextAlign.Center,
                )
                if (showRule) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(ruleWidth)
                            .height(2.dp)
                            .background(colors.primary, RoundedCornerShape(999.dp)),
                    )
                }
                if (showLabel) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = artist.uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = labelSize,
                        color = colors.textSecondary,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private fun decodeArtwork(context: Context, hash: String): ImageBitmap? {
    val file = File(LibraryPaths.artworkDir(context), hash)
    if (!file.isFile) {
        return null
    }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return null
    }

    var sampleSize = 1
    while (
        bounds.outWidth / (sampleSize * 2) >= MAX_ARTWORK_EDGE &&
        bounds.outHeight / (sampleSize * 2) >= MAX_ARTWORK_EDGE
    ) {
        sampleSize *= 2
    }

    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
}

private const val MAX_ARTWORK_EDGE = 1_024
