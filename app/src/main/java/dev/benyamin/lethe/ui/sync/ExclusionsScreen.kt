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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.ExclusionUi
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.panelRow
import dev.benyamin.lethe.ui.components.panelRowPosition
import dev.benyamin.lethe.ui.theme.LocalLetheColors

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

    ChromeScreen(
        chrome = {
            DetailChromeBar(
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
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("exclusions-screen"),
    ) { topInset ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = topInset + 8.dp,
                bottom = 24.dp,
            ),
        ) {
            item(key = "header") {
                DetailHeaderContent(
                    title = stringResource(R.string.exclusions_title),
                    showArtwork = false,
                )
            }
            if (exclusions.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = stringResource(R.string.exclusions_empty_title),
                        body = stringResource(R.string.exclusions_empty_body),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                    )
                }
            } else {
                itemsIndexed(exclusions, key = { _, item -> item.trackId }) { index, item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .panelRow(panelRowPosition(index, exclusions.size)),
                    ) {
                        ExclusionRow(
                            item = item,
                            onRestore = { onRestore(item.trackId) },
                        )
                        if (index < exclusions.lastIndex) {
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
