package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.components.AlbumCard
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatTotalDuration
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
    val dateLabel = remember {
        LocalDate.now()
            .format(DateTimeFormatter.ofPattern("EEEE, d MMM"))
            .uppercase(Locale.getDefault())
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("library-home"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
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
                Box(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(
                            R.string.library_week_stats,
                            formatTotalDuration(home.weekStats.listeningMs),
                            pluralStringResource(
                                R.plurals.library_play_count,
                                home.weekStats.plays,
                                formatCount(home.weekStats.plays),
                            ),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textBody,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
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
