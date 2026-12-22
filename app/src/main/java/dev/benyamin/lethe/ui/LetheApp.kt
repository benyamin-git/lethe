package dev.benyamin.lethe.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.benyamin.lethe.R
import dev.benyamin.lethe.navigation.Destination
import dev.benyamin.lethe.navigation.LetheNavHost
import dev.benyamin.lethe.playback.UnavailableTrack
import dev.benyamin.lethe.ui.components.AddToPlaylistSheet
import dev.benyamin.lethe.ui.components.DuplicateTracksDialog
import dev.benyamin.lethe.ui.components.MiniPlayer
import dev.benyamin.lethe.ui.components.UnavailableTrackSheet
import dev.benyamin.lethe.ui.dialogs.DeleteTracksDialog
import dev.benyamin.lethe.ui.library.MergeActions
import dev.benyamin.lethe.ui.library.MergeSheet
import dev.benyamin.lethe.ui.library.MergeViewModel
import dev.benyamin.lethe.ui.library.MoveTracksSheet
import dev.benyamin.lethe.ui.library.SelectionActions
import dev.benyamin.lethe.ui.nowplaying.NowPlayingUiState
import dev.benyamin.lethe.ui.nowplaying.NowPlayingViewModel
import dev.benyamin.lethe.ui.playlist.PlaylistEditSheet
import dev.benyamin.lethe.ui.settings.SettingsViewModel
import dev.benyamin.lethe.ui.tags.BulkEditError
import dev.benyamin.lethe.ui.tags.BulkEditSheet
import dev.benyamin.lethe.ui.tags.BulkEditViewModel
import dev.benyamin.lethe.ui.theme.Accent
import dev.benyamin.lethe.ui.theme.FontMode
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.ui.theme.LocalHazeState
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.ThemeMode
import dev.chrisbanes.haze.rememberHazeState

@Composable
fun LetheApp() {
    val playbackViewModel: NowPlayingViewModel = hiltViewModel()
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val playbackState by playbackViewModel.state.collectAsStateWithLifecycle()
    val unavailableTrack by playbackViewModel.unavailable.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.state.collectAsStateWithLifecycle()
    val onboardingCompleted by settingsViewModel.onboardingCompleted.collectAsStateWithLifecycle()

    var startDestination by rememberSaveable { mutableStateOf<String?>(null) }
    val completed = onboardingCompleted
    LaunchedEffect(completed) {
        if (startDestination == null && completed != null) {
            startDestination = if (completed) {
                Destination.Library.route
            } else {
                Destination.Onboarding.route
            }
        }
    }

    val start = startDestination
    if (start == null) {
        LetheTheme(mode = settingsState.theme, accent = settingsState.accent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LocalLetheColors.current.background),
            )
        }
    } else {
        LetheRoot(
            playbackState = playbackState,
            onPlayPause = playbackViewModel::togglePlayPause,
            onToggleFavourite = playbackViewModel::setFavourite,
            onStopPlayback = playbackViewModel::clearQueue,
            themeMode = settingsState.theme,
            accent = settingsState.accent,
            fontMode = settingsState.font,
            glassEnabled = settingsState.glass,
            conflictCount = settingsState.sync.conflictCount,
            startDestination = start,
            unavailableTrack = unavailableTrack,
            canDownloadUnavailable = unavailableTrack?.canDownload == true,
            onDownloadUnavailable = playbackViewModel::downloadUnavailableTrack,
            onRemoveUnavailable = playbackViewModel::removeUnavailableTrack,
            onDismissUnavailable = playbackViewModel::dismissUnavailable,
        )
    }
}

@Composable
fun LetheRoot(
    playbackState: NowPlayingUiState = NowPlayingUiState(),
    onPlayPause: () -> Unit = {},
    onToggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
    onStopPlayback: () -> Unit = {},
    themeMode: ThemeMode = ThemeMode.System,
    accent: Accent = Accent.Blue,
    fontMode: FontMode = FontMode.App,
    glassEnabled: Boolean = true,
    conflictCount: Int = 0,
    startDestination: String = Destination.Library.route,
    unavailableTrack: UnavailableTrack? = null,
    canDownloadUnavailable: Boolean = false,
    onDownloadUnavailable: () -> Unit = {},
    onRemoveUnavailable: () -> Unit = {},
    onDismissUnavailable: () -> Unit = {},
) {
    val navController = rememberNavController()
    val bulkEditViewModel: BulkEditViewModel = hiltViewModel()
    val bulkState by bulkEditViewModel.state.collectAsStateWithLifecycle()
    val mergeViewModel: MergeViewModel = hiltViewModel()
    val mergeState by mergeViewModel.state.collectAsStateWithLifecycle()
    val playlists by bulkEditViewModel.playlists.collectAsStateWithLifecycle()
    val moveFolders by bulkEditViewModel.moveFolders.collectAsStateWithLifecycle()
    val selectionActions = SelectionActions(
        enterSelection = bulkEditViewModel::enterSelection,
        toggle = bulkEditViewModel::toggle,
        selectAll = bulkEditViewModel::selectAllVisible,
        clear = bulkEditViewModel::clearSelection,
        editTags = bulkEditViewModel::openBulkEdit,
        writeTags = bulkEditViewModel::writeTags,
        addToPlaylist = bulkEditViewModel::openPlaylistPicker,
        requestMove = bulkEditViewModel::openMovePicker,
        requestDelete = bulkEditViewModel::requestDelete,
        enterFolderSelection = bulkEditViewModel::enterFolderSelection,
        toggleFolder = bulkEditViewModel::toggleFolder,
        selectFolders = bulkEditViewModel::selectFolders,
    )

    BackHandler(
        enabled = bulkState.selection.active &&
            !bulkState.editing &&
            !bulkState.confirmingDelete,
    ) {
        bulkEditViewModel.clearSelection()
    }

    val hazeState = rememberHazeState()
    LetheTheme(mode = themeMode, accent = accent, fontMode = fontMode, glassEnabled = glassEnabled) {
        CompositionLocalProvider(LocalHazeState provides hazeState) {
            LetheScaffold(
                navController = navController,
                miniPlayerVisible = playbackState.track != null,
                selectionActive = bulkState.selection.active,
                conflictCount = conflictCount,
                hazeState = hazeState,
                miniPlayer = {
                    if (playbackState.track != null) {
                        MiniPlayer(
                            state = playbackState,
                            onOpen = {
                                navController.navigate(Destination.NowPlaying.route) {
                                    launchSingleTop = true
                                }
                            },
                            onPlayPause = onPlayPause,
                            onClose = onStopPlayback,
                        )
                    }
                },
            ) {
                LetheNavHost(
                    navController = navController,
                    startDestination = startDestination,
                    selection = bulkState.selection,
                    selectionActions = selectionActions,
                    folderMarks = bulkState.folderMarks,
                    onMergeTrack = mergeViewModel::start,
                    onDeleteTrack = bulkEditViewModel::requestTrackDelete,
                    onToggleFavourite = onToggleFavourite,
                )
            }

            if (mergeState.open) {
                MergeSheet(
                    state = mergeState,
                    actions = MergeActions(
                        dismiss = mergeViewModel::dismiss,
                        setQuery = mergeViewModel::setQuery,
                        choose = mergeViewModel::choose,
                        setMetadataSide = mergeViewModel::setMetadataSide,
                        setAudioSide = mergeViewModel::setAudioSide,
                        backToPicker = mergeViewModel::backToPicker,
                        requestConfirm = mergeViewModel::requestConfirm,
                        cancelConfirm = mergeViewModel::cancelConfirm,
                        confirm = mergeViewModel::confirm,
                    ),
                )
            }

            if (bulkState.editing) {
                BulkEditSheet(
                    trackCount = bulkState.selection.count,
                    busy = bulkState.busy,
                    error = bulkState.error,
                    sharedValues = bulkState.sharedValues,
                    onApply = bulkEditViewModel::applyBulk,
                    onDismiss = bulkEditViewModel::closeBulkEdit,
                )
            }
            if (bulkState.confirmingDelete) {
                DeleteTracksDialog(
                    trackCount = bulkState.deleteTrackCount,
                    playlistCount = bulkState.deletePlaylistCount,
                    deviceAvailable = bulkState.deleteDeviceAvailable,
                    busy = bulkState.busy,
                    error = bulkState.error == BulkEditError.DeleteFailed,
                    onConfirm = bulkEditViewModel::confirmDelete,
                    onDismiss = bulkEditViewModel::cancelDelete,
                )
            }

            if (bulkState.playlistPicker) {
                AddToPlaylistSheet(
                    playlists = playlists,
                    trackCount = bulkState.selection.count,
                    onChoose = bulkEditViewModel::addSelectionToPlaylist,
                    onNewPlaylist = bulkEditViewModel::startCreatingPlaylist,
                    onDismiss = bulkEditViewModel::closePlaylistPicker,
                    error = bulkState.playlistError,
                )
            }
            if (bulkState.movePicker) {
                MoveTracksSheet(
                    folders = moveFolders,
                    trackCount = bulkState.selection.count,
                    busy = bulkState.busy,
                    error = bulkState.error,
                    onMove = bulkEditViewModel::moveSelection,
                    onDismiss = bulkEditViewModel::closeMovePicker,
                )
            }
            if (bulkState.creatingPlaylist) {
                PlaylistEditSheet(
                    title = stringResource(R.string.playlist_edit_new_title),
                    initialName = "",
                    initialDescription = "",
                    onSave = bulkEditViewModel::createPlaylistFromSelection,
                    onDismiss = bulkEditViewModel::cancelCreatingPlaylist,
                    error = bulkState.playlistError,
                )
            }
            bulkState.duplicatePrompt?.let { prompt ->
                DuplicateTracksDialog(
                    duplicateCount = prompt.duplicateCount,
                    onAddAnyway = bulkEditViewModel::confirmDuplicates,
                    onCancel = bulkEditViewModel::cancelDuplicates,
                )
            }
            unavailableTrack?.let { track ->
                UnavailableTrackSheet(
                    title = track.title,
                    canDownload = canDownloadUnavailable,
                    onDownload = onDownloadUnavailable,
                    onRemove = onRemoveUnavailable,
                    onDismiss = onDismissUnavailable,
                )
            }
        }
    }
}
