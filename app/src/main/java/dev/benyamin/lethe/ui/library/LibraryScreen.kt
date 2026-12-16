package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.components.LetheMark
import dev.benyamin.lethe.ui.components.SelectionBar
import dev.benyamin.lethe.ui.playlist.PlaylistEditSheet
import dev.benyamin.lethe.ui.theme.GlassChromeStack
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.hazeContentSource
import kotlinx.coroutines.flow.Flow

val LocalLibraryChromeInset = staticCompositionLocalOf { 0.dp }

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    songs: Flow<PagingData<Track>>,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
    folderMarks: Map<String, Set<String>> = emptyMap(),
) {
    val colors = LocalLetheColors.current
    var creatingPlaylist by rememberSaveable { mutableStateOf(false) }
    val chromeHeight = 96.dp
    val showSelectionBar = selection.active &&
        (state.selectedTab == LibraryTab.Songs ||
            state.selectedTab == LibraryTab.Favourites ||
            state.selectedTab == LibraryTab.Folders)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("library-screen"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeContentSource(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    CompositionLocalProvider(
                        LocalLibraryChromeInset provides
                            if (selection.active) 0.dp else chromeHeight,
                    ) {
                        when (state.selectedTab) {
                            LibraryTab.Home -> HomeTab(
                                state = state,
                                actions = actions,
                            )
                            LibraryTab.Songs -> SongsTab(
                                songs = songs,
                                count = state.songCount,
                                sort = state.songSort,
                                filter = state.songFilter,
                                genres = state.genres,
                                actions = actions,
                                selection = selection,
                                selectionActions = selectionActions,
                            )
                            LibraryTab.Favourites -> FavouritesTab(
                                state = state,
                                actions = actions,
                                selection = selection,
                                selectionActions = selectionActions,
                            )
                            LibraryTab.Albums -> AlbumsTab(
                                albums = state.albums,
                                onOpen = actions.openAlbum,
                            )
                            LibraryTab.Artists -> ArtistsTab(
                                artists = state.artists,
                                onOpen = actions.openArtist,
                            )
                            LibraryTab.Genres -> GenresTab(
                                genres = state.genres,
                                onOpen = actions.openGenre,
                            )
                            LibraryTab.Playlists -> PlaylistsTab(
                                playlists = state.playlists,
                                onOpen = actions.openPlaylist,
                                onCreate = { creatingPlaylist = true },
                            )
                            LibraryTab.Folders -> FoldersTab(
                                folders = state.folders,
                                onOpen = actions.openFolder,
                                selection = selection,
                                selectionActions = selectionActions,
                                folderMarks = folderMarks,
                            )
                        }
                    }
                }

                if (showSelectionBar) {
                    SelectionBar(
                        onEditTags = selectionActions.editTags,
                        onDelete = selectionActions.requestDelete,
                        onWriteTags = selectionActions.writeTags,
                        onAddToPlaylist = selectionActions.addToPlaylist,
                    )
                }
            }
        }

        if (!selection.active) {
            GlassChromeStack(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp)
                        .testTag("library-header"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LetheMark(modifier = Modifier.size(32.dp))
                    Text(
                        text = stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp)
                            .semantics { heading() },
                    )
                    IconButton(
                        onClick = actions.openSearch,
                        modifier = Modifier.testTag("library-search"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_search),
                            contentDescription = stringResource(R.string.nav_search),
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                LibraryTabBar(selected = state.selectedTab, onSelect = actions.selectTab)
            }
        }
    }

    if (creatingPlaylist) {
        PlaylistEditSheet(
            title = stringResource(R.string.playlist_edit_new_title),
            initialName = "",
            initialDescription = "",
            onSave = { name, description ->
                creatingPlaylist = false
                actions.createPlaylist(name, description, actions.openPlaylist)
            },
            onDismiss = { creatingPlaylist = false },
        )
    }
}
