package dev.benyamin.lethe.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.DetailHeader
import dev.benyamin.lethe.ui.components.FolderRow
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.PlayShuffleRow
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun FolderScreen(
    state: FolderUiState,
    actions: DetailActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("folder-screen"),
    ) {
        DetailHeader(
            title = state.displayName,
            subtitle = state.path,
            meta = pluralStringResource(
                R.plurals.library_song_count,
                state.tracks.size,
                formatCount(state.tracks.size),
            ),
            onBack = onBack,
        )
        if (state.tracks.isNotEmpty()) {
            PlayShuffleRow(onPlay = actions.play, onShuffle = actions.shuffle)
        }
        ListPanel(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("folder-tracks"),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                if (state.subfolders.isEmpty() && state.tracks.isEmpty()) {
                    item { DetailEmptyState() }
                } else {
                    if (state.subfolders.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = stringResource(R.string.detail_subfolders),
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                        itemsIndexed(
                            state.subfolders,
                            key = { _, folder -> folder.path },
                        ) { index, folder ->
                            FolderRow(
                                folder = folder,
                                onClick = { actions.openFolder(folder.path) },
                            )
                            if (index < state.subfolders.lastIndex) {
                                HorizontalDivider(
                                    color = colors.outlineSoft,
                                    thickness = 1.dp,
                                )
                            }
                        }
                    }
                    if (state.tracks.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = stringResource(R.string.detail_songs),
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                        detailTrackItems(state.tracks, actions.playSong)
                    }
                }
            }
        }
    }
}
