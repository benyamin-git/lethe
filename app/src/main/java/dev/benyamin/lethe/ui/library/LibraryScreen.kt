package dev.benyamin.lethe.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.LetheMark
import dev.benyamin.lethe.ui.components.SelectionBar
import dev.benyamin.lethe.ui.components.SelectionHeaderContent
import dev.benyamin.lethe.ui.playlist.PlaylistEditSheet
import dev.benyamin.lethe.ui.sync.SyncServerContent
import dev.benyamin.lethe.ui.sync.SyncSetupActions
import dev.benyamin.lethe.ui.sync.SyncSetupUiState
import dev.benyamin.lethe.ui.theme.LocalLetheColors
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
    importState: ImportUiState = ImportUiState(),
    serverState: SyncSetupUiState = SyncSetupUiState(),
    serverActions: SyncSetupActions = SyncSetupActions(),
) {
    val colors = LocalLetheColors.current
    val pagedSongs = songs.collectAsLazyPagingItems()
    var creatingPlaylist by rememberSaveable { mutableStateOf(false) }
    var addingMusic by rememberSaveable { mutableStateOf(false) }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> if (uris.isNotEmpty()) actions.importFiles(uris) }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let { picked -> actions.importFolder(picked) } }
    val showSelectionBar = selection.active &&
        (state.selectedTab == LibraryTab.Songs ||
            state.selectedTab == LibraryTab.Favourites ||
            state.selectedTab == LibraryTab.Folders)

    val normalChrome: @Composable () -> Unit = {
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
                onClick = { addingMusic = true },
                modifier = Modifier.testTag("library-add-music"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_plus),
                    contentDescription = stringResource(R.string.library_add_music),
                    tint = colors.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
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

    val tabContent: @Composable (topInset: Dp) -> Unit = { topInset ->
        CompositionLocalProvider(LocalLibraryChromeInset provides topInset) {
            when (state.selectedTab) {
                LibraryTab.Home -> HomeTab(
                    state = state,
                    actions = actions,
                )
                LibraryTab.Songs -> SongsTab(
                    items = pagedSongs,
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
                LibraryTab.Server -> SyncServerContent(
                    state = serverState,
                    actions = serverActions,
                    topInset = topInset,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("library-server"),
                )
            }
        }
    }

    val selectionSelectAll: () -> Unit = {
        when (state.selectedTab) {
            LibraryTab.Songs -> selectionActions.selectAll(
                pagedSongs.itemSnapshotList.items.map { track -> track.id },
            )
            LibraryTab.Favourites -> selectionActions.selectAll(
                state.favourites.map { track -> track.id },
            )
            LibraryTab.Folders -> selectionActions.selectFolders(
                state.folders.map { folder -> folder.path },
            )
            else -> Unit
        }
    }

    ChromeScreen(
        chrome = {
            if (selection.active && showSelectionBar) {
                SelectionHeaderContent(
                    count = selection.count,
                    onClose = selectionActions.clear,
                    onSelectAll = selectionSelectAll,
                )
            } else {
                normalChrome()
            }
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("library-screen"),
    ) { topInset ->
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                tabContent(topInset)
            }
            if (selection.active && showSelectionBar) {
                SelectionBar(
                    onEditTags = selectionActions.editTags,
                    onDelete = selectionActions.requestDelete,
                    onWriteTags = selectionActions.writeTags,
                    onAddToPlaylist = selectionActions.addToPlaylist,
                    onMove = if (state.selectedTab == LibraryTab.Folders) {
                        selectionActions.requestMove
                    } else {
                        null
                    },
                )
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

    if (addingMusic) {
        AddMusicSheet(
            state = importState,
            onChooseFiles = { filePicker.launch(arrayOf("audio/*")) },
            onChooseFolder = { folderPicker.launch(null) },
            onDismiss = {
                addingMusic = false
                actions.clearImportResult()
            },
        )
    }
}
