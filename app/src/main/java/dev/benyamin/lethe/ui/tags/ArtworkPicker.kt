package dev.benyamin.lethe.ui.tags

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.tags.MAX_ARTWORK_BYTES
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Artwork tile with Change and Remove actions. Returns null from [onPicked]
 * when the selected document cannot be read; size and type validation happen
 * in the view model so the error can be shown inline.
 */
@Composable
fun ArtworkPicker(
    title: String,
    meta: String,
    artworkHash: String?,
    pendingArtwork: ByteArray?,
    onPicked: (ByteArray?) -> Unit,
    onRemove: () -> Unit,
    showRemove: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(12.dp)

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            onPicked(readAtMost(context, uri, MAX_ARTWORK_BYTES + 1))
        }
    }

    val preview by produceState<ImageBitmap?>(initialValue = null, pendingArtwork) {
        value = pendingArtwork?.let { bytes ->
            withContext(Dispatchers.IO) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
    }

    Row(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (preview != null) {
            Image(
                bitmap = preview!!,
                contentDescription = null,
                modifier = Modifier
                    .size(96.dp)
                    .clip(shape),
                contentScale = ContentScale.Crop,
            )
        } else {
            Artwork(
                artworkHash = artworkHash,
                title = title,
                artist = meta,
                modifier = Modifier.size(96.dp),
                shape = shape,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title.ifBlank { stringResource(R.string.tag_untitled) },
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            TextButton(
                onClick = { launcher.launch("image/*") },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tag-artwork-change"),
            ) {
                Text(
                    text = stringResource(R.string.tag_artwork_change),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                )
            }
            if (showRemove) {
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tag-artwork-remove"),
                ) {
                    Text(
                        text = stringResource(R.string.tag_artwork_remove),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                    )
                }
            }
        }
    }
}

/** Reads the picked image but never more than [limit] bytes. */
private fun readAtMost(context: android.content.Context, uri: Uri, limit: Int): ByteArray? =
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (output.size() <= limit) {
                val read = input.read(buffer)
                if (read < 0) {
                    break
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }.getOrNull()
