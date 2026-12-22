package dev.benyamin.lethe.ui.library

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.ArtistSummary
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.FolderSummary
import dev.benyamin.lethe.data.library.GenreSummary
import dev.benyamin.lethe.data.library.ImportManager
import dev.benyamin.lethe.data.library.ImportProgress
import dev.benyamin.lethe.data.library.ImportResult
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.SongFilter
import dev.benyamin.lethe.data.library.SongSort
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.playlist.PlaylistRepository
import dev.benyamin.lethe.data.settings.LibraryViewPreferences
import dev.benyamin.lethe.data.sync.ConflictRepository
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorStatus
import dev.benyamin.lethe.data.sync.SyncProgress
import dev.benyamin.lethe.data.sync.SyncProgressStore
import dev.benyamin.lethe.data.stats.StatsRepository
import dev.benyamin.lethe.data.stats.fallbackContinueAlbums
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.navigation.LIBRARY_TAB_KEY
import dev.benyamin.lethe.playback.PlaybackController
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WeekStats(
    val listeningMs: Long = 0L,
    val plays: Int = 0,
    val artists: Int = 0,
)

data class HomeUiState(
    val greeting: String = "",
    val continueAlbums: List<AlbumSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val weekStats: WeekStats = WeekStats(),
    val recentlyAdded: List<Track> = emptyList(),
    val conflictCount: Int = 0,
    val storage: MirrorStatus = MirrorStatus(),
    val sync: SyncProgress = SyncProgress(),
)

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.Home,
    val home: HomeUiState = HomeUiState(),
    val songCount: Int = 0,
    val favourites: List<Track> = emptyList(),
    val favouriteCount: Int = 0,
    val songSort: SongSort = SongSort.Title,
    val songFilter: SongFilter = SongFilter(),
    val albums: List<AlbumSummary> = emptyList(),
    val artists: List<ArtistSummary> = emptyList(),
    val genres: List<GenreSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val folders: List<FolderSummary> = emptyList(),
)

data class ImportUiState(
    val importing: Boolean = false,
    val progress: ImportProgress? = null,
    val result: ImportResult? = null,
    val failed: Boolean = false,
)

data class LibraryActions(
    val selectTab: (LibraryTab) -> Unit,
    val playSong: (ids: List<String>, startIndex: Int) -> Unit,
    val playFavourites: (shuffle: Boolean) -> Unit = {},
    val openAlbum: (String) -> Unit,
    val openArtist: (String) -> Unit,
    val openGenre: (String) -> Unit,
    val openPlaylist: (String) -> Unit,
    val openFolder: (String) -> Unit,
    val openStats: () -> Unit,
    val openSearch: () -> Unit,
    val openConflicts: () -> Unit,
    val setSongSort: (SongSort) -> Unit,
    val setSongFilter: (SongFilter) -> Unit,
    val createPlaylist: (name: String, description: String, onCreated: (String) -> Unit) -> Unit,
    val openMerge: (String) -> Unit = {},
    val removeFromDevice: (String) -> Unit = {},
    val downloadTrack: (String) -> Unit = {},
    val toggleFavourite: (String, Boolean) -> Unit = { _, _ -> },
    val importFiles: (List<Uri>) -> Unit = {},
    val importFolder: (Uri) -> Unit = {},
    val clearImportResult: () -> Unit = {},
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val playlistRepository: PlaylistRepository,
    private val preferences: LibraryViewPreferences,
    private val playbackController: PlaybackController,
    private val statsRepository: StatsRepository,
    conflictRepository: ConflictRepository,
    trackDao: TrackDao,
    private val mirrorManager: MirrorManager,
    private val progressStore: SyncProgressStore,
    private val exclusions: ExclusionRepository,
    private val savedStateHandle: SavedStateHandle,
    private val importManager: ImportManager,
) : ViewModel() {

    init {
        viewModelScope.launch { mirrorManager.refreshStatus() }
    }

    private val selectedTab = savedStateHandle.getStateFlow(LIBRARY_TAB_KEY, LibraryTab.Home)

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    val songs: Flow<PagingData<Track>> = combine(
        preferences.songSort,
        preferences.songFilter,
    ) { sort, filter -> sort to filter }
        .flatMapLatest { (sort, filter) -> libraryRepository.songs(sort, filter) }
        .cachedIn(viewModelScope)

    private val summaries = combine(
        libraryRepository.albums(),
        libraryRepository.artists(),
        libraryRepository.genres(),
    ) { albums, artists, genres -> Summaries(albums, artists, genres) }

    private val homeStats = combine(
        statsRepository.recentlyPlayedAlbums(CONTINUE_LIMIT),
        statsRepository.currentWeek(),
    ) { continueAlbums, week ->
        HomeStats(
            continueAlbums = continueAlbums,
            weekStats = WeekStats(
                listeningMs = week.listeningMs,
                plays = week.plays,
                artists = week.artists,
            ),
        )
    }

    private val collections = combine(
        libraryRepository.playlists(),
        libraryRepository.folders(),
        trackDao.observeCount(),
        homeStats,
        conflictRepository.observeCount(),
    ) { playlists, folders, count, stats, conflicts ->
        Collections(playlists, folders, count, stats, conflicts)
    }

    private val recentAndStorage = combine(
        libraryRepository.recentlyAdded(RECENT_LIMIT),
        mirrorManager.status,
        progressStore.progress,
    ) { tracks, storage, sync -> RecentAndStorage(tracks, storage, sync) }

    private val favouritesState = combine(
        libraryRepository.favourites(),
        libraryRepository.favouriteCount(),
    ) { favourites, count -> FavouritesState(favourites, count) }

    private val tabAndSummaries = combine(selectedTab, summaries) { tab, sums ->
        tab to sums
    }

    private val sortAndFilter = combine(
        preferences.songSort,
        preferences.songFilter,
    ) { sort, filter -> sort to filter }

    val state: StateFlow<LibraryUiState> = combine(
        tabAndSummaries,
        collections,
        recentAndStorage,
        sortAndFilter,
        favouritesState,
    ) { (tab, sums), cols, recent, sortFilter, favourites ->
        LibraryUiState(
            selectedTab = tab,
            home = HomeUiState(
                greeting = greetingFor(LocalTime.now().hour),
                continueAlbums = cols.stats.continueAlbums.ifEmpty {
                    fallbackContinueAlbums(recent.tracks, sums.albums, CONTINUE_LIMIT)
                },
                playlists = cols.playlists,
                weekStats = cols.stats.weekStats,
                recentlyAdded = recent.tracks,
                conflictCount = cols.conflicts,
                storage = recent.storage,
                sync = recent.sync,
            ),
            songCount = cols.count,
            favourites = favourites.tracks,
            favouriteCount = favourites.count,
            songSort = sortFilter.first,
            songFilter = sortFilter.second,
            albums = sums.albums,
            artists = sums.artists,
            genres = sums.genres,
            playlists = cols.playlists,
            folders = cols.folders,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(),
    )

    fun selectTab(tab: LibraryTab) {
        savedStateHandle[LIBRARY_TAB_KEY] = tab
    }

    fun setSongSort(sort: SongSort) {
        viewModelScope.launch { preferences.setSongSort(sort) }
    }

    fun setSongFilter(filter: SongFilter) {
        viewModelScope.launch { preferences.setSongFilter(filter) }
    }

    fun playSong(ids: List<String>, startIndex: Int) {
        playbackController.playTracks(ids, startIndex)
    }

    fun playFavourites(shuffle: Boolean) {
        val ids = state.value.favourites.map { track -> track.id }
        if (ids.isEmpty()) {
            return
        }
        playbackController.playTracks(ids, 0, shuffle)
    }

    fun createPlaylist(name: String, description: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            onCreated(playlistRepository.create(name, description))
        }
    }

    fun removeFromDevice(trackId: String) {
        viewModelScope.launch { exclusions.excludeTrack(trackId) }
    }

    fun downloadTrack(trackId: String) {
        viewModelScope.launch { exclusions.restoreTrack(trackId) }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        startImport { onProgress -> importManager.importFiles(uris, onProgress) }
    }

    fun importFolder(uri: Uri) {
        startImport { onProgress -> importManager.importTree(uri, onProgress) }
    }

    fun clearImportResult() {
        if (!_importState.value.importing) {
            _importState.value = ImportUiState()
        }
    }

    private fun startImport(block: suspend ((ImportProgress) -> Unit) -> ImportResult) {
        if (_importState.value.importing) return
        viewModelScope.launch {
            _importState.value = ImportUiState(importing = true)
            runCatching {
                block { progress ->
                    _importState.update { current -> current.copy(progress = progress) }
                }
            }.onSuccess { result ->
                _importState.value = ImportUiState(result = result)
            }.onFailure {
                _importState.value = ImportUiState(failed = true)
            }
        }
    }

    private data class Summaries(
        val albums: List<AlbumSummary>,
        val artists: List<ArtistSummary>,
        val genres: List<GenreSummary>,
    )

    private data class Collections(
        val playlists: List<PlaylistSummary>,
        val folders: List<FolderSummary>,
        val count: Int,
        val stats: HomeStats,
        val conflicts: Int,
    )

    private data class HomeStats(
        val continueAlbums: List<AlbumSummary>,
        val weekStats: WeekStats,
    )

    private data class RecentAndStorage(
        val tracks: List<Track>,
        val storage: MirrorStatus,
        val sync: SyncProgress,
    )

    private data class FavouritesState(
        val tracks: List<Track>,
        val count: Int,
    )

    private companion object {
        const val RECENT_LIMIT = 6
        const val CONTINUE_LIMIT = 6
    }
}

internal fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    in 18..22 -> "Good evening"
    else -> "Good night"
}
