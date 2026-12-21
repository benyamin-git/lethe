package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.AlbumCard
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.sync.SyncProgressCard
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeTab(
    state: LibraryUiState,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val home = state.home
    var dismissedCount by rememberSaveable { mutableStateOf<Int?>(null) }
    var dismissedStorage by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(home.storage.lowStorage) {
        if (!home.storage.lowStorage) {
            dismissedStorage = false
        }
    }
    val dateLabel = remember {
        LocalDate.now()
            .format(DateTimeFormatter.ofPattern("EEEE, d MMM"))
            .uppercase(Locale.getDefault())
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("library-home"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = LocalLibraryChromeInset.current + 8.dp,
            bottom = 24.dp,
        ),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                )
                Text(
                    text = home.greeting,
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    modifier = Modifier.testTag("library-greeting"),
                )
                Text(
                    text = stringResource(
                        R.string.library_home_counts,
                        pluralStringResource(
                            R.plurals.library_song_count,
                            state.songCount,
                            formatCount(state.songCount),
                        ),
                        pluralStringResource(
                            R.plurals.library_album_count,
                            state.albums.size,
                            formatCount(state.albums.size),
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }

        if (home.sync.running) {
            item {
                SyncProgressCard(
                    progress = home.sync,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        if (home.conflictCount > 0 && dismissedCount != home.conflictCount) {
            item {
                ConflictBanner(
                    count = home.conflictCount,
                    onClick = actions.openConflicts,
                    modifier = Modifier.padding(top = 12.dp),
                    onDismiss = { dismissedCount = home.conflictCount },
                )
            }
        }

        if (home.storage.lowStorage && !dismissedStorage) {
            item {
                StorageWarningBanner(
                    status = home.storage,
                    onDismiss = { dismissedStorage = true },
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        item {
            SectionHeader(
                title = stringResource(R.string.library_section_continue),
                actionLabel = stringResource(R.string.library_see_all),
                actionTag = "home-continue-see-all",
                onAction = { actions.selectTab(LibraryTab.Albums) },
            )
        }
        if (home.continueAlbums.isEmpty()) {
            item {
                EmptyState(
                    title = stringResource(R.string.library_empty_continue),
                    body = stringResource(R.string.library_empty_continue_body),
                )
            }
        } else {
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
                ) {
                    items(home.continueAlbums, key = { it.key }) { album ->
                        AlbumCard(
                            album = album,
                            onClick = { actions.openAlbum(album.key) },
                            modifier = Modifier.width(128.dp),
                        )
                    }
                }
            }
        }

        if (state.favouriteCount > 0) {
            item {
                SectionHeader(
                    title = stringResource(R.string.library_section_favourites),
                    actionLabel = stringResource(R.string.favourites_see_all),
                    actionTag = "home-favourites-see-all",
                    onAction = { actions.selectTab(LibraryTab.Favourites) },
                )
            }
            item {
                ListPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home-favourites"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.library_song_count,
                                state.favouriteCount,
                                formatCount(state.favouriteCount),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { actions.playFavourites(false) },
                            modifier = Modifier.testTag("home-favourites-play"),
                        ) {
                            Text(
                                text = stringResource(R.string.favourites_play_all),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primary,
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = stringResource(R.string.library_section_playlists),
                actionLabel = stringResource(R.string.library_see_all),
                actionTag = "home-playlists-see-all",
                onAction = { actions.selectTab(LibraryTab.Playlists) },
            )
        }
        if (home.playlists.isEmpty()) {
            item {
                EmptyState(
                    title = stringResource(R.string.library_empty_playlists),
                    body = stringResource(R.string.library_empty_playlists_body),
                )
            }
        } else {
            item {
                val playlists = home.playlists.take(HOME_PLAYLISTS)
                ListPanel(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        playlists.forEachIndexed { index, playlist ->
                            PlaylistRow(
                                playlist = playlist,
                                onClick = { actions.openPlaylist(playlist.id) },
                            )
                            if (index < playlists.lastIndex) {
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

        item {
            SectionHeader(
                title = stringResource(R.string.library_section_week),
                actionLabel = stringResource(R.string.library_stats),
                actionTag = "home-week-stats",
                onAction = actions.openStats,
            )
        }
        item {
            if (home.weekStats.plays == 0) {
                EmptyState(
                    title = stringResource(R.string.library_empty_week),
                    body = stringResource(R.string.library_empty_week_body),
                )
            } else {
                ListPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home-week-card"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeekStatCell(
                            label = stringResource(R.string.stats_listening),
                            value = formatTotalDuration(home.weekStats.listeningMs),
                            modifier = Modifier.weight(1f),
                        )
                        WeekDivider()
                        WeekStatCell(
                            label = stringResource(R.string.stats_plays),
                            value = formatCount(home.weekStats.plays),
                            modifier = Modifier.weight(1f),
                        )
                        WeekDivider()
                        WeekStatCell(
                            label = stringResource(R.string.stats_artists),
                            value = formatCount(home.weekStats.artists),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = stringResource(R.string.library_section_recent),
                actionLabel = stringResource(R.string.library_see_all),
                actionTag = "home-recent-see-all",
                onAction = { actions.selectTab(LibraryTab.Songs) },
            )
        }
        if (home.recentlyAdded.isEmpty()) {
            item {
                EmptyState(title = stringResource(R.string.library_empty_recent))
            }
        } else {
            item {
                ListPanel(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        home.recentlyAdded.forEachIndexed { index, track ->
                            SongRow(
                                track = track,
                                onClick = {
                                    actions.playSong(
                                        home.recentlyAdded.map { it.id },
                                        index,
                                    )
                                },
                                onToggleFavourite = {
                                    actions.toggleFavourite(track.id, !track.favourite)
                                },
                            )
                            if (index < home.recentlyAdded.lastIndex) {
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
}

private const val HOME_PLAYLISTS = 3

@Composable
private fun WeekStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun WeekDivider() {
    val colors = LocalLetheColors.current

    Box(
        modifier = Modifier
            .width(1.dp)
            .height(36.dp)
            .background(colors.outlineSoft),
    )
}
