package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.GlassChromeStack
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale

/** Pinned bar content for detail pages: back arrow plus optional label and actions. */
@Composable
fun DetailChromeBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    topLabel: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalLetheColors.current

    if (topLabel != null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 8.dp)
                    .size(48.dp)
                    .testTag("detail-back"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.detail_back),
                    tint = colors.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = topLabel.uppercase(Locale.ROOT),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
                letterSpacing = 1.5.sp,
                modifier = Modifier.align(Alignment.Center),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp),
                content = actions,
            )
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("detail-back"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.detail_back),
                    tint = colors.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            actions()
        }
    }
}

/** Scrollable artwork, title and meta block of a detail header. */
@Composable
fun DetailHeaderContent(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    meta: String? = null,
    footnote: String? = null,
    artworkHash: String? = null,
    artworkShape: Shape = RoundedCornerShape(12.dp),
    artworkArtist: String = "",
    showArtwork: Boolean = artworkHash != null,
    artwork: (@Composable () -> Unit)? = null,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (artwork != null) {
            artwork()
            Spacer(modifier = Modifier.width(16.dp))
        } else if (showArtwork) {
            Artwork(
                artworkHash = artworkHash,
                title = title,
                artist = artworkArtist,
                modifier = Modifier.size(96.dp),
                shape = artworkShape,
            )
            Spacer(modifier = Modifier.width(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (meta != null) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (footnote != null) {
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/**
 * Temporary wrapper for screens not yet converted to ChromeScreen. New code
 * composes DetailChromeBar and DetailHeaderContent inside ChromeScreen.
 */
@Composable
fun DetailHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    meta: String? = null,
    footnote: String? = null,
    topLabel: String? = null,
    artworkHash: String? = null,
    artworkShape: Shape = RoundedCornerShape(12.dp),
    artworkArtist: String = "",
    showArtwork: Boolean = artworkHash != null,
    artwork: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth()) {
        GlassChromeStack(modifier = Modifier.fillMaxWidth()) {
            DetailChromeBar(
                onBack = onBack,
                topLabel = topLabel,
                actions = actions,
            )
        }
        DetailHeaderContent(
            title = title,
            subtitle = subtitle,
            meta = meta,
            footnote = footnote,
            artworkHash = artworkHash,
            artworkShape = artworkShape,
            artworkArtist = artworkArtist,
            showArtwork = showArtwork,
            artwork = artwork,
        )
    }
}
