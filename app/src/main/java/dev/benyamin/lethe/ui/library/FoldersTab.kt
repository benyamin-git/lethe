package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.FolderSummary
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.FolderRow
import dev.benyamin.lethe.ui.components.ListPanel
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
                FolderRow(folder = folder, onClick = { onOpen(folder.path) })
                if (index < folders.lastIndex) {
                    HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                }
            }
        }
    }
}
