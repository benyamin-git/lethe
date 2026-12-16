package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.SelectionHeaderContent
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun FoldersTab(
    folders: List<FolderSummary>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
    folderMarks: Map<String, Set<String>> = emptyMap(),
) {
    if (folders.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.library_empty_folders),
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    val colors = LocalLetheColors.current

    val content: @Composable (topInset: androidx.compose.ui.unit.Dp) -> Unit = { topInset ->
        ListPanel(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("library-folders"),
                contentPadding = PaddingValues(
                    top = topInset + 4.dp,
                    bottom = 4.dp,
                ),
            ) {
                itemsIndexed(folders, key = { _, folder -> folder.path }) { index, folder ->
                    FolderRow(
                        folder = folder,
                        onClick = {
                            if (selection.active) {
                                selectionActions.toggleFolder(folder.path)
                            } else {
                                onOpen(folder.path)
                            }
                        },
                        onLongClick = {
                            selectionActions.enterFolderSelection(folder.path)
                        },
                        selected = folderSelectionState(
                            selection = selection,
                            folderMarks = folderMarks,
                            path = folder.path,
                        ),
                    )
                    if (index < folders.lastIndex) {
                        HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                    }
                }
            }
        }
    }

    if (selection.active) {
        ChromeScreen(
            chrome = {
                SelectionHeaderContent(
                    count = selection.count,
                    onClose = selectionActions.clear,
                    onSelectAll = {
                        selectionActions.selectFolders(folders.map { folder -> folder.path })
                    },
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { topInset -> content(topInset) }
    } else {
        content(LocalLibraryChromeInset.current)
    }
}

/**
 * `null` outside selection mode, otherwise whether every track under [path] is
 * selected. A subtree that has not been resolved yet reads as unselected.
 */
internal fun folderSelectionState(
    selection: SelectionState,
    folderMarks: Map<String, Set<String>>,
    path: String,
): Boolean? {
    if (!selection.active) {
        return null
    }
    val ids = folderMarks[path] ?: return false
    return ids.isNotEmpty() && ids.all { id -> id in selection.selectedIds }
}
