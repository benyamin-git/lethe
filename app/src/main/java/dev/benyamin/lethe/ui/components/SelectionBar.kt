package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.GlassChromeStack
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/** Pinned selection bar content: close, count and select-all. */
@Composable
fun SelectionHeaderContent(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("selection-header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onClose,
            modifier = Modifier
                .padding(start = 4.dp)
                .testTag("selection-exit"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.selection_exit),
                tint = colors.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = stringResource(R.string.selection_count, formatCount(count)),
            style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .testTag("selection-count"),
        )
        TextButton(
            onClick = onSelectAll,
            modifier = Modifier
                .padding(end = 4.dp)
                .heightIn(min = 48.dp)
                .testTag("selection-select-all"),
        ) {
            Text(
                text = stringResource(R.string.selection_select_all),
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
            )
        }
    }
}

/**
 * Temporary wrapper for screens not yet converted to ChromeScreen.
 */
@Composable
fun SelectionHeader(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassChromeStack(modifier = modifier.fillMaxWidth()) {
        SelectionHeaderContent(
            count = count,
            onClose = onClose,
            onSelectAll = onSelectAll,
        )
    }
}

/** Bottom action bar for the current selection. */
@Composable
fun SelectionBar(
    onEditTags: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onWriteTags: () -> Unit = {},
    onAddToPlaylist: () -> Unit = {},
) {
    val colors = LocalLetheColors.current

    GlassChromeStack(
        modifier = modifier
            .fillMaxWidth()
            .testTag("selection-bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            SelectionAction(
                iconRes = R.drawable.ic_edit,
                label = stringResource(R.string.tag_title),
                tint = colors.primary,
                onClick = onEditTags,
                modifier = Modifier
                    .weight(1f)
                    .testTag("selection-edit"),
            )
            SelectionAction(
                iconRes = R.drawable.ic_tag,
                label = stringResource(R.string.selection_write_tags),
                tint = colors.primary,
                onClick = onWriteTags,
                modifier = Modifier
                    .weight(1f)
                    .testTag("selection-write"),
            )
            SelectionAction(
                iconRes = R.drawable.ic_queue,
                label = stringResource(R.string.selection_playlist),
                tint = colors.primary,
                onClick = onAddToPlaylist,
                modifier = Modifier
                    .weight(1f)
                    .testTag("selection-playlist"),
            )
            SelectionAction(
                iconRes = R.drawable.ic_delete,
                label = stringResource(R.string.selection_delete),
                tint = colors.loss,
                onClick = onDelete,
                modifier = Modifier
                    .weight(1f)
                    .testTag("selection-delete"),
            )
        }
    }
}

@Composable
private fun SelectionAction(
    iconRes: Int,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
