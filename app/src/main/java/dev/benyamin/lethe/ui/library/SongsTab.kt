package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.GenreSummary
import dev.benyamin.lethe.data.library.SongFilter
import dev.benyamin.lethe.data.library.SongSort
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.SelectionHeaderContent
import dev.benyamin.lethe.ui.components.panelRow
import dev.benyamin.lethe.ui.components.panelRowPosition
import dev.benyamin.lethe.ui.components.SongRow
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import dev.benyamin.lethe.ui.theme.letheSheetColor
import dev.benyamin.lethe.ui.theme.letheMenuColor
import dev.benyamin.lethe.ui.theme.glassTint

@Composable
fun SongsTab(
    songs: Flow<PagingData<Track>>,
    count: Int,
    sort: SongSort,
    filter: SongFilter,
    genres: List<GenreSummary>,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
    selection: SelectionState = SelectionState(),
    selectionActions: SelectionActions = SelectionActions(),
) {
    val colors = LocalLetheColors.current
    val items = songs.collectAsLazyPagingItems()
    var sortExpanded by remember { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }

    val content: @Composable (Dp) -> Unit = { topInset ->
        val refreshing = items.loadState.refresh is LoadState.Loading
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("library-songs"),
            contentPadding = PaddingValues(
                top = topInset + 4.dp,
                bottom = if (selection.active) 0.dp else 16.dp,
            ),
        ) {
            item(key = "songs-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.library_song_count,
                            count,
                            formatCount(count),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("songs-count"),
                    )

                    Box {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { sortExpanded = true }
                                .testTag("songs-sort")
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sort),
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(sort.labelRes()),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        DropdownMenu(
                            containerColor = letheMenuColor(),
                            expanded = sortExpanded,
                            onDismissRequest = { sortExpanded = false },
                        ) {
                            SongSort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(option.labelRes())) },
                                    onClick = {
                                        sortExpanded = false
                                        actions.setSongSort(option)
                                    },
                                    modifier = Modifier.testTag(
                                        "songs-sort-${option.name.lowercase(Locale.ROOT)}",
                                    ),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { showFilters = true },
                        modifier = Modifier.testTag("songs-filter"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_filter),
                            contentDescription = stringResource(R.string.library_filter),
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            if (items.itemCount == 0 && !refreshing) {
                item(key = "songs-empty") {
                    EmptyState(
                        title = stringResource(R.string.library_empty_songs),
                        body = stringResource(R.string.library_empty_songs_body),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                    )
                }
            } else {
                items(
                    count = items.itemCount,
                    key = items.itemKey { track -> track.id },
                ) { index ->
                    val track = items[index] ?: return@items
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .panelRow(panelRowPosition(index, items.itemCount)),
                    ) {
                        SongRow(
                            track = track,
                            selected = if (selection.active) {
                                track.id in selection.selectedIds
                            } else {
                                null
                            },
                            onClick = {
                                if (selection.active) {
                                    selectionActions.toggle(track.id)
                                } else {
                                    val visible = items.itemSnapshotList.items.map { it.id }
                                    actions.playSong(visible, index)
                                }
                            },
                            onLongClick = { selectionActions.enterSelection(track.id) },
                            onMerge = if (selection.active) {
                                null
                            } else {
                                { actions.openMerge(track.id) }
                            },
                            onRemoveFromDevice = if (selection.active) {
                                null
                            } else {
                                { actions.removeFromDevice(track.id) }
                            },
                            onDownload = if (selection.active) {
                                null
                            } else {
                                { actions.downloadTrack(track.id) }
                            },
                            onToggleFavourite = {
                                actions.toggleFavourite(track.id, !track.favourite)
                            },
                        )
                        if (index < items.itemCount - 1) {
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

    if (selection.active) {
        ChromeScreen(
            chrome = {
                SelectionHeaderContent(
                    count = selection.count,
                    onClose = selectionActions.clear,
                    onSelectAll = {
                        selectionActions.selectAll(
                            items.itemSnapshotList.items.map { track -> track.id },
                        )
                    },
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { topInset -> content(topInset) }
    } else {
        content(LocalLibraryChromeInset.current)
    }

    if (showFilters) {
        FilterSheet(
            filter = filter,
            genres = genres,
            onApply = actions.setSongFilter,
            onDismiss = { showFilters = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(
    filter: SongFilter,
    genres: List<GenreSummary>,
    onApply: (SongFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLetheColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = letheSheetColor(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.library_filter_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )

            FilterGroup(
                title = stringResource(R.string.library_filter_genre),
                tagPrefix = "filter-genre",
                options = listOf(null to stringResource(R.string.library_filter_all)) +
                    genres.map { genre -> genre.name to genre.name },
                selected = filter.genre,
                onSelect = { genre -> onApply(filter.copy(genre = genre)) },
            )

            FilterGroup(
                title = stringResource(R.string.library_filter_format),
                tagPrefix = "filter-format",
                options = listOf(null to stringResource(R.string.library_filter_all)) +
                    AudioFormat.entries.map { format ->
                        format.wireValue to format.name.uppercase(Locale.ROOT)
                    },
                selected = filter.format?.wireValue,
                onSelect = { wire ->
                    onApply(filter.copy(format = wire?.let(AudioFormat::fromWire)))
                },
            )

            FilterGroup(
                title = stringResource(R.string.library_filter_availability),
                tagPrefix = "filter-availability",
                options = listOf(null to stringResource(R.string.library_filter_all)) +
                    TrackAvailability.entries.map { availability ->
                        availability.name to stringResource(availability.labelRes())
                    },
                selected = filter.availability?.name,
                onSelect = { name ->
                    onApply(
                        filter.copy(
                            availability = name?.let { saved ->
                                TrackAvailability.entries.firstOrNull { it.name == saved }
                            },
                        ),
                    )
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { onApply(SongFilter()) },
                    modifier = Modifier.testTag("filter-clear"),
                ) {
                    Text(stringResource(R.string.library_filter_clear))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("filter-done"),
                ) {
                    Text(stringResource(R.string.library_filter_done))
                }
            }
        }
    }
}

@Composable
private fun FilterGroup(
    title: String,
    tagPrefix: String,
    options: List<Pair<String?, String>>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    val colors = LocalLetheColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val shape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(shape)
                        .then(
                            if (isSelected) {
                                Modifier.background(colors.primary, shape)
                            } else {
                                Modifier.glassTint(shape, showBorder = true)
                            },
                        )
                        .then(
                            if (isSelected) {
                                Modifier.border(1.dp, colors.primary, shape)
                            } else {
                                Modifier
                            },
                        )
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(value) },
                        )
                        .testTag("$tagPrefix-${value ?: "all"}")
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) colors.onPrimary else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun SongSort.labelRes(): Int = when (this) {
    SongSort.Title -> R.string.library_sort_title
    SongSort.Artist -> R.string.library_sort_artist
    SongSort.Album -> R.string.library_sort_album
    SongSort.DateAdded -> R.string.library_sort_date_added
    SongSort.Duration -> R.string.library_sort_duration
}

private fun TrackAvailability.labelRes(): Int = when (this) {
    TrackAvailability.Downloaded -> R.string.library_availability_downloaded
    TrackAvailability.Missing -> R.string.library_availability_missing
    TrackAvailability.Excluded -> R.string.library_availability_excluded
}
