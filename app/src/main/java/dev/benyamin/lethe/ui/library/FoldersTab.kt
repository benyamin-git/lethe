package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.FolderSummary
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.CountChip
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun FoldersTab(
    folders: List<FolderSummary>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (folders.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.library_empty_folders),
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    val colors = LocalLetheColors.current

    ListPanel(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("library-folders"),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            itemsIndexed(folders, key = { _, folder -> folder.path }) { index, folder ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable(role = Role.Button) { onOpen(folder.path) }
                        .testTag("folder-row-${folder.path}")
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(
                        artworkHash = null,
                        title = folder.displayName,
                        artist = stringResource(R.string.library_tab_folders),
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
                            text = folder.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = folder.path,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CountChip(
                        text = pluralStringResource(
                            R.plurals.library_song_count,
                            folder.trackCount,
                            formatCount(folder.trackCount),
                        ),
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
                if (index < folders.lastIndex) {
                    HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                }
            }
        }
    }
}
