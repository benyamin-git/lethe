package dev.benyamin.lethe.ui.components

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.benyamin.lethe.data.library.LibraryPaths
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.io.File
import java.util.Locale

/**
 * Square artwork loaded from the content-addressed artwork store through Coil.
 * While the image loads, or when there is no usable file, the Quiet Current
 * monogram tile remains visible underneath.
 */
@Composable
fun ArtworkImage(
    artworkHash: String?,
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    showBorder: Boolean = true,
    tileColor: Color? = null,
    borderColor: Color? = null,
) {
    val context = LocalContext.current
    val colors = LocalLetheColors.current
    val request = remember(artworkHash, context) {
        artworkHash?.let { hash ->
            ImageRequest.Builder(context)
                .data(File(LibraryPaths.artworkDir(context), hash))
                .crossfade(true)
                .build()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(tileColor ?: colors.surface3)
            .then(
                if (showBorder) {
                    Modifier.border(1.dp, borderColor ?: colors.outlineVariant, shape)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val width = maxWidth
        val letterSize = (width.value * 0.11f + 8f).coerceIn(12f, 40f).sp
        val labelSize = (width.value * 0.045f).coerceIn(7f, 12f).sp
        val ruleWidth = (width * 0.28f).coerceIn(20.dp, 64.dp)
        val showLabel = width >= 280.dp
        val showRule = width >= 200.dp

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.testTag("artwork-fallback"),
        ) {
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

        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("artwork-image"),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
