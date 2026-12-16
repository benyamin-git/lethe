package dev.benyamin.lethe.ui.stats

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.stats.TopAlbum
import dev.benyamin.lethe.data.stats.TopArtist
import dev.benyamin.lethe.data.stats.TopGenre
import dev.benyamin.lethe.data.stats.TopTrack
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.theme.GlassChromeStack
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.hazeContentSource
import dev.benyamin.lethe.ui.theme.letheMenuColor

@Composable
fun StatsScreen(
    state: StatsUiState,
    years: List<Int>,
    actions: StatsActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    var yearMenuOpen by remember { mutableStateOf(false) }
    var openList by remember { mutableStateOf<TopList?>(null) }
    val rangeLabel = if (state.range.allTime) {
        stringResource(R.string.stats_year_all)
    } else {
        state.range.year?.toString().orEmpty()
    }
    val summary = state.summary

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("stats-screen"),
    ) {
        when {
            summary == null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeContentSource(),
            )
            summary.plays == 0 -> {
                val title = if (state.range.allTime) {
                    stringResource(R.string.stats_empty_all_time)
                } else {
                    stringResource(R.string.stats_empty_year, state.range.year ?: 0)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeContentSource()
                        .padding(top = 48.dp, start = 16.dp, end = 16.dp),
                ) {
                    EmptyState(
                        title = title,
                        body = stringResource(R.string.stats_empty_body),
                    )
                }
            }
            else -> StatsContent(
                state = state,
                summaryLabel = stringResource(R.string.stats_listening_range, rangeLabel),
                onSeeAll = { list -> openList = list },
                actions = actions,
                modifier = Modifier
                    .fillMaxSize()
                    .hazeContentSource(),
            )
        }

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
                    .testTag("stats-header"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.stats_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Box {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { yearMenuOpen = true }
                            .testTag("stats-year-chip")
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = rangeLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_down),
                            contentDescription = stringResource(R.string.stats_change_year),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = yearMenuOpen,
                        onDismissRequest = { yearMenuOpen = false },
                        containerColor = letheMenuColor(),
                    ) {
                        years.forEach { year ->
                            DropdownMenuItem(
                                text = { Text(year.toString()) },
                                onClick = {
                                    yearMenuOpen = false
                                    actions.selectYear(year)
                                },
                                modifier = Modifier.testTag("stats-year-$year"),
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.stats_year_all)) },
                            onClick = {
                                yearMenuOpen = false
                                actions.selectAllTime()
                            },
                            modifier = Modifier.testTag("stats-year-all"),
                        )
                    }
                }
            }
        }
    }

    val list = openList
    if (list != null) {
        val sheet = when (list) {
            TopList.Artists -> stringResource(R.string.stats_top_artists) to
                state.topArtists.map { artist -> artist.toRankItem() }
            TopList.Albums -> stringResource(R.string.stats_top_albums) to
                state.topAlbums.map { album -> album.toRankItem() }
            TopList.Tracks -> stringResource(R.string.stats_top_tracks) to
                state.topTracks.map { track -> track.toRankItem() }
        }
        StatsTopListSheet(
            title = sheet.first,
            items = sheet.second,
            onDismiss = { openList = null },
        )
    }
}

@Composable
private fun StatsContent(
    state: StatsUiState,
    summaryLabel: String,
    onSeeAll: (TopList) -> Unit,
    actions: StatsActions,
    modifier: Modifier = Modifier,
) {
    val summary = state.summary ?: return
    val colors = LocalLetheColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stats-content"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 56.dp,
            bottom = 24.dp,
        ),
    ) {
        item {
            StatsSummaryPanel(summary = summary, label = summaryLabel)
        }
        item {
            StatsGrid(summary = summary, modifier = Modifier.padding(top = 12.dp))
        }
        if (state.topArtists.isNotEmpty()) {
            item {
                TopListSection(
                    title = stringResource(R.string.stats_top_artists),
                    actionTag = "stats-see-all-artists",
                    onSeeAll = { onSeeAll(TopList.Artists) },
                    items = state.topArtists.map { artist -> artist.toRankItem() },
                    tagPrefix = "stats-artist-row",
                )
            }
        }
        if (state.topAlbums.isNotEmpty()) {
            item {
                TopListSection(
                    title = stringResource(R.string.stats_top_albums),
                    actionTag = "stats-see-all-albums",
                    onSeeAll = { onSeeAll(TopList.Albums) },
                    items = state.topAlbums.map { album -> album.toRankItem() },
                    tagPrefix = "stats-album-row",
                )
            }
        }
        if (state.topTracks.isNotEmpty()) {
            item {
                TopListSection(
                    title = stringResource(R.string.stats_top_tracks),
                    actionTag = "stats-see-all-tracks",
                    onSeeAll = { onSeeAll(TopList.Tracks) },
                    items = state.topTracks.map { track -> track.toRankItem() },
                    tagPrefix = "stats-track-row",
                )
            }
        }
        if (state.topGenres.isNotEmpty()) {
            item {
                SectionHeader(title = stringResource(R.string.stats_top_genres))
                StatsGenreBars(
                    genres = state.topGenres,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item {
            SectionHeader(
                title = stringResource(R.string.stats_listening),
                trailing = stringResource(R.string.stats_last_12_weeks),
            )
            StatsHeatmap(
                cells = state.heatmap,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        val recapYear = state.range.year?.takeIf { !state.range.allTime }
        if (recapYear != null) {
            item {
                SectionHeader(title = stringResource(R.string.stats_year_review))
                StatsRecapCard(
                    year = recapYear,
                    summary = summary,
                    onOpen = { actions.openRecap(recapYear) },
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        item {
            Box(modifier = Modifier.padding(4.dp))
        }
    }
}

@Composable
private fun TopListSection(
    title: String,
    actionTag: String,
    onSeeAll: () -> Unit,
    items: List<StatsRankItem>,
    tagPrefix: String,
) {
    val colors = LocalLetheColors.current

    Column {
        SectionHeader(
            title = title,
            actionLabel = stringResource(R.string.stats_see_all),
            actionTag = actionTag,
            onAction = onSeeAll,
        )
        ListPanel(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        ) {
            Column {
                items.take(INLINE_LIMIT).forEachIndexed { index, item ->
                    StatsRankRow(
                        rank = index + 1,
                        item = item,
                        tag = "$tagPrefix-$index",
                    )
                    if (index < items.take(INLINE_LIMIT).lastIndex) {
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

private fun TopArtist.toRankItem(): StatsRankItem = StatsRankItem(
    name = name,
    plays = plays,
    listeningMs = listeningMs,
    artworkHash = artworkHash,
)

private fun TopAlbum.toRankItem(): StatsRankItem = StatsRankItem(
    name = name,
    plays = plays,
    listeningMs = listeningMs,
    artworkHash = artworkHash,
)

private fun TopTrack.toRankItem(): StatsRankItem = StatsRankItem(
    name = name,
    plays = plays,
    listeningMs = listeningMs,
    artworkHash = artworkHash,
)

private fun TopGenre.toRankItem(): StatsRankItem = StatsRankItem(
    name = name,
    plays = plays,
    listeningMs = listeningMs,
    artworkHash = artworkHash,
)

private enum class TopList { Artists, Albums, Tracks }

private const val INLINE_LIMIT = 5
