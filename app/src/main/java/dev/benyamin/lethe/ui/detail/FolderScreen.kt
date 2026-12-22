package dev.benyamin.lethe.ui.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.components.FolderRow
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.SelectionBar
import dev.benyamin.lethe.ui.components.SelectionHeaderContent
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.panelRow
import dev.benyamin.lethe.ui.components.panelRowPosition
import dev.benyamin.lethe.ui.library.SelectionActions
import dev.benyamin.lethe.ui.library.SelectionState
import dev.benyamin.lethe.ui.library.folderSelectionState
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun FolderScreen(
    state: FolderUiState,
    actions: DetailActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
    folderMarks: Map<String, Set<String>> = emptyMap(),
) {
    val colors = LocalLetheColors.current

    ChromeScreen(
        chrome = {
            if (selection.active) {
                SelectionHeaderContent(
                    count = selection.count,
                    onClose = selectionActions.clear,
                    onSelectAll = {
                        selectionActions.selectAll(state.tracks.map { track -> track.id })
                    },
                )
            } else {
                DetailChromeBar(onBack = onBack)
            }
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("folder-screen"),
    ) { topInset ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("folder-tracks"),
                contentPadding = PaddingValues(
                    top = topInset + 8.dp,
                    bottom = if (selection.active) 80.dp else 16.dp,
                ),
            ) {
                if (!selection.active) {
                    item(key = "header") {
                        DetailHeaderContent(
                            title = state.displayName,
                            subtitle = state.path,
                            meta = pluralStringResource(
                                R.plurals.library_song_count,
                                state.tracks.size,
                                formatCount(state.tracks.size),
                            ),
                        )
                    }
                    if (state.tracks.isNotEmpty()) {
                        item(key = "actions") {
                            PlayShuffleRow(onPlay = actions.play, onShuffle = actions.shuffle)
                        }
                    }
                }
                if (state.subfolders.isEmpty() && state.tracks.isEmpty()) {
                    item(key = "empty") { DetailEmptyState() }
                } else {
                    if (state.subfolders.isNotEmpty()) {
                        item(key = "subfolders-header") {
                            SectionHeader(
                                title = stringResource(R.string.detail_subfolders),
                                modifier = Modifier.padding(horizontal = 24.dp),
                            )
                        }
                        itemsIndexed(
                            state.subfolders,
                            key = { _, folder -> folder.path },
                        ) { index, folder ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .panelRow(panelRowPosition(index, state.subfolders.size)),
                            ) {
                                FolderRow(
                                    folder = folder,
                                    onClick = {
                                        if (selection.active) {
                                            selectionActions.toggleFolder(folder.path)
                                        } else {
                                            actions.openFolder(folder.path)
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
                                if (index < state.subfolders.lastIndex) {
                                    HorizontalDivider(
                                        color = colors.outlineSoft,
                                        thickness = 1.dp,
                                    )
                                }
                            }
                        }
                    }
                    if (state.tracks.isNotEmpty()) {
                        item(key = "songs-header") {
                            SectionHeader(
                                title = stringResource(R.string.detail_songs),
                                modifier = Modifier.padding(horizontal = 24.dp),
                            )
                        }
                        detailTrackItems(
                            tracks = state.tracks,
                            onPlaySong = actions.playSong,
                            selection = selection,
                            selectionActions = selectionActions,
                            onToggleFavourite = actions.toggleFavourite,
                        )
                    }
                }
            }
            if (selection.active) {
                SelectionBar(
                    onEditTags = selectionActions.editTags,
                    onDelete = selectionActions.requestDelete,
                    onWriteTags = selectionActions.writeTags,
                    onAddToPlaylist = selectionActions.addToPlaylist,
                    onMove = selectionActions.requestMove,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}
