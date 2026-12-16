package dev.benyamin.lethe.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.ExclusionUi
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.DetailHeader
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.screenBackground

/** Tracks kept on the server only, with one-tap download per row. */
@Composable
fun ExclusionsScreen(
    exclusions: List<ExclusionUi>,
    onRestore: (String) -> Unit,
    onRestoreAll: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .screenBackground()
            .testTag("exclusions-screen"),
    ) {
        DetailHeader(
            title = stringResource(R.string.exclusions_title),
            onBack = onBack,
            actions = {
                if (exclusions.isNotEmpty()) {
                    TextButton(
                        onClick = onRestoreAll,
                        modifier = Modifier.testTag("exclusions-restore-all"),
                    ) {
                        Text(stringResource(R.string.exclusions_restore_all))
                    }
                }
            },
        )
        ListPanel(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (exclusions.isEmpty()) {
                EmptyState(
                    title = stringResource(R.string.exclusions_empty_title),
                    body = stringResource(R.string.exclusions_empty_body),
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(exclusions, key = { item -> item.trackId }) { item ->
                        ExclusionRow(
                            item = item,
                            onRestore = { onRestore(item.trackId) },
                        )
                        if (item != exclusions.last()) {
                            HorizontalDivider(
                                color = colors.outlineSoft,
                                thickness = 1.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExclusionRow(
    item: ExclusionUi,
    onRestore: () -> Unit,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag("exclusion-${item.trackId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            artworkHash = item.artworkHash,
            title = item.title,
            artist = item.artist,
            modifier = Modifier.size(44.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.library_song_meta, item.artist, item.album),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(
            onClick = onRestore,
            modifier = Modifier.testTag("exclusion-restore-${item.trackId}"),
        ) {
            Text(stringResource(R.string.exclusions_restore))
        }
    }
}
