package dev.benyamin.lethe.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.ActiveTransfer
import dev.benyamin.lethe.data.sync.BlobKind
import dev.benyamin.lethe.data.sync.BlobRef
import dev.benyamin.lethe.data.sync.ConflictType
import dev.benyamin.lethe.data.sync.ConflictUi
import dev.benyamin.lethe.data.sync.TransferFailure
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.LetheDropdownMenu
import dev.benyamin.lethe.ui.components.LetheTextField
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.components.panelRow
import dev.benyamin.lethe.ui.components.panelRowPosition
import dev.benyamin.lethe.ui.conflicts.conflictSummary
import dev.benyamin.lethe.ui.conflicts.conflictTypeLabel
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassTint
import dev.benyamin.lethe.util.FileSize

private const val CONFLICT_PREVIEW_LIMIT = 5
private const val MISSING_PREVIEW_LIMIT = 8

internal enum class MissingFilter { All, Tracks, Covers, Failed }

internal enum class MissingSort { Default, Title, Size }

/** Conflicts waiting for review, reachable directly from the server page. */
@Composable
internal fun SyncConflictsSection(
    conflicts: List<ConflictUi>,
    onReviewAll: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val shown = conflicts.take(CONFLICT_PREVIEW_LIMIT)

    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.conflicts_title),
            actionLabel = stringResource(R.string.sync_conflicts_review_all),
            actionTag = "sync-conflicts-review-all",
            onAction = onReviewAll,
        )
        Text(
            text = pluralStringResource(
                R.plurals.conflicts_need_review,
                conflicts.size,
                conflicts.size,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colors.warning,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
        ListPanel(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .testTag("sync-conflicts"),
        ) {
            Column {
                shown.forEachIndexed { index, conflict ->
                    SyncConflictRow(
                        conflict = conflict,
                        onClick = { onOpen(conflict.id) },
                    )
                    if (index < shown.lastIndex) {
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

@Composable
private fun SyncConflictRow(
    conflict: ConflictUi,
    onClick: () -> Unit,
) {
    val colors = LocalLetheColors.current
    val title = conflict.title.ifBlank {
        stringResource(
            when (conflict.type) {
                ConflictType.Track -> R.string.conflicts_deleted_track
                ConflictType.Playlist -> R.string.conflicts_deleted_playlist
            },
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 64.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("sync-conflict-${conflict.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(colors.surface1, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_sync),
                contentDescription = null,
                tint = if (conflict.serverDeleted || conflict.mineDeleted) {
                    colors.warning
                } else {
                    colors.primary
                },
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = conflictTypeLabel(conflict.type).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = conflictSummary(conflict),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.conflicts_review),
            style = MaterialTheme.typography.labelLarge,
            color = colors.primary,
        )
    }
}

/**
 * Missing server blobs plus the local-vs-server counts. Rows are emitted
 * directly so a large library stays lazy while keeping one grouped panel.
 */
internal fun LazyListScope.syncMissingItems(
    state: SyncSetupUiState,
    expanded: Boolean,
    filter: MissingFilter,
    sort: MissingSort,
    query: String,
    onToggleExpanded: () -> Unit,
    onFilterChange: (MissingFilter) -> Unit,
    onSortChange: (MissingSort) -> Unit,
    onQueryChange: (String) -> Unit,
    onDownloadAll: () -> Unit,
    onDownloadRef: (BlobRef) -> Unit,
    onExclude: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenStorage: () -> Unit,
) {
    val missing = state.missing
    val mirror = state.mirrorStatus
    val serverTracks = state.status?.serverTracks ?: 0
    val audioCount = missing.count { ref -> ref.kind == BlobKind.Audio }
    val artworkCount = missing.count { ref -> ref.kind == BlobKind.Artwork }
    val failedKeys = state.downloads.failed.associateBy { failure -> failure.key }
    val text = query.trim()
    val filtered = missing.asSequence().filter { ref ->
        val isFailed = failedKeys[ref.key] != null
        val matchesFilter = when (filter) {
            MissingFilter.All -> true
            MissingFilter.Tracks -> ref.kind == BlobKind.Audio
            MissingFilter.Covers -> ref.kind == BlobKind.Artwork
            MissingFilter.Failed -> isFailed
        }
        val matchesQuery = text.isEmpty() ||
            listOfNotNull(ref.title, ref.artist, ref.album)
                .any { value -> value.contains(text, ignoreCase = true) }
        matchesFilter && matchesQuery
    }.let { sequence ->
        when (sort) {
            MissingSort.Default -> sequence.toList()
            MissingSort.Title -> sequence.sortedWith(
                compareBy(
                    { ref -> ref.title.orEmpty().lowercase() },
                    { ref -> ref.artist.orEmpty().lowercase() },
                ),
            )
            MissingSort.Size -> sequence.sortedByDescending { ref -> ref.size }
        }
    }
    val showToggle = filtered.size > MISSING_PREVIEW_LIMIT
    val shown = if (expanded) filtered else filtered.take(MISSING_PREVIEW_LIMIT)
    val downloadReason = when {
        state.authRevoked -> R.string.sync_missing_reason_token
        mirror.lowStorage -> R.string.sync_missing_reason_space
        state.downloads.running -> R.string.sync_missing_reason_running
        state.busy -> R.string.sync_missing_reason_busy
        state.status?.online == false -> R.string.sync_missing_reason_offline
        else -> null
    }
    val canDownloadSingle = state.configured && !state.authRevoked &&
        !state.busy && !state.downloads.running && !mirror.lowStorage &&
        state.status?.online != false

    item(key = "sync-missing-header") {
        SectionHeader(
            title = stringResource(R.string.sync_missing_title),
            trailing = if (!showToggle) {
                pluralStringResource(
                    R.plurals.sync_missing_count,
                    filtered.size,
                    filtered.size,
                )
            } else {
                null
            },
            actionLabel = if (showToggle) {
                stringResource(
                    if (expanded) R.string.sync_missing_show_less
                    else R.string.sync_missing_show_all,
                )
            } else {
                null
            },
            actionTag = "sync-missing-toggle",
            onAction = if (showToggle) onToggleExpanded else null,
        )
    }
    item(key = "sync-missing-summary") {
        MissingSummary(
            missingCount = missing.size,
            audioCount = audioCount,
            artworkCount = artworkCount,
            state = state,
            serverTracks = serverTracks,
            downloadReason = downloadReason,
            onDownloadAll = onDownloadAll,
            onOpenStorage = onOpenStorage,
        )
    }
    item(key = "sync-missing-controls") {
        MissingFilterControls(
            filter = filter,
            onFilter = onFilterChange,
            sort = sort,
            onSort = onSortChange,
            query = query,
            onQueryChange = onQueryChange,
        )
    }
    if (filtered.isEmpty()) {
        item(key = "sync-missing-no-results") {
            Text(
                text = stringResource(R.string.sync_missing_no_results),
                style = MaterialTheme.typography.bodySmall,
                color = LocalLetheColors.current.textSecondary,
                modifier = Modifier
                    .padding(horizontal = 4.dp, vertical = 12.dp)
                    .testTag("sync-missing-no-results"),
            )
        }
        return
    }
    itemsIndexed(
        items = shown,
        key = { _, ref -> "sync-missing-${ref.key}" },
    ) { index, ref ->
        val active = state.downloads.active.firstOrNull { transfer ->
            transfer.hash == ref.hash &&
                transfer.kind == ref.kind &&
                (ref.kind != BlobKind.Audio || transfer.trackId == ref.trackId)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .panelRow(panelRowPosition(index, shown.size))
                .testTag("sync-missing-${ref.hash.take(8)}"),
        ) {
            MissingBlobRow(
                ref = ref,
                active = active,
                failed = failedKeys[ref.key],
                downloadsRunning = state.downloads.running,
                lowStorage = mirror.lowStorage,
                downloadEnabled = canDownloadSingle,
                onDownload = { onDownloadRef(ref) },
                onExclude = if (ref.kind == BlobKind.Audio && ref.trackId != null) {
                    { onExclude(ref.trackId) }
                } else {
                    null
                },
                onOpenAlbum = if (!ref.album.isNullOrBlank() &&
                    (!ref.albumArtist.isNullOrBlank() || !ref.artist.isNullOrBlank())
                ) {
                    {
                        val albumArtist = ref.albumArtist?.takeIf { it.isNotBlank() } ?: ref.artist
                        onOpenAlbum("$albumArtist|${ref.album}")
                    }
                } else {
                    null
                },
            )
            if (index < shown.lastIndex) {
                HorizontalDivider(
                    color = LocalLetheColors.current.outlineSoft,
                    thickness = 1.dp,
                )
            }
        }
    }
}

@Composable
private fun MissingSummary(
    missingCount: Int,
    audioCount: Int,
    artworkCount: Int,
    state: SyncSetupUiState,
    serverTracks: Int,
    downloadReason: Int?,
    onDownloadAll: () -> Unit,
    onOpenStorage: () -> Unit,
) {
    val colors = LocalLetheColors.current
    val mirror = state.mirrorStatus

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (mirror.lowStorage && missingCount > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(
                        R.string.storage_low_space_note,
                        FileSize.format(mirror.shortfallBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.warning,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sync-missing-blocked"),
                )
                TextButton(
                    onClick = onOpenStorage,
                    modifier = Modifier.testTag("sync-missing-storage"),
                ) {
                    Text(stringResource(R.string.storage_title))
                }
            }
        } else if (missingCount > 0) {
            val audioLabel = pluralStringResource(
                R.plurals.sync_missing_audio_count,
                audioCount,
                audioCount,
            )
            val artworkLabel = pluralStringResource(
                R.plurals.sync_missing_artwork_count,
                artworkCount,
                artworkCount,
            )
            val summary = if (mirror.bytesNeeded > 0) {
                val size = FileSize.format(mirror.bytesNeeded)
                when {
                    audioCount > 0 && artworkCount > 0 -> stringResource(
                        R.string.sync_missing_summary_both,
                        audioLabel,
                        artworkLabel,
                        size,
                    )
                    audioCount > 0 -> pluralStringResource(
                        R.plurals.sync_missing_audio_summary,
                        audioCount,
                        audioCount,
                        size,
                    )
                    else -> pluralStringResource(
                        R.plurals.sync_missing_artwork_summary,
                        artworkCount,
                        artworkCount,
                        size,
                    )
                }
            } else {
                when {
                    audioCount > 0 && artworkCount > 0 -> stringResource(
                        R.string.sync_missing_summary_both_no_size,
                        audioLabel,
                        artworkLabel,
                    )
                    audioCount > 0 -> pluralStringResource(
                        R.plurals.sync_missing_audio_summary_no_size,
                        audioCount,
                        audioCount,
                    )
                    else -> pluralStringResource(
                        R.plurals.sync_missing_artwork_summary_no_size,
                        artworkCount,
                        artworkCount,
                    )
                }
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.testTag("sync-missing-summary-text"),
            )
        }
        if (serverTracks > 0 || state.localTracks > 0) {
            Text(
                text = stringResource(
                    R.string.sync_missing_comparison,
                    pluralStringResource(
                        R.plurals.sync_server_tracks,
                        serverTracks,
                        serverTracks,
                    ),
                    pluralStringResource(
                        R.plurals.sync_server_tracks,
                        state.localTracks,
                        state.localTracks,
                    ),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.testTag("sync-missing-comparison"),
            )
        }
        if (state.configured && !state.authRevoked && missingCount > 0) {
            Button(
                onClick = onDownloadAll,
                enabled = downloadReason == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .heightIn(min = 48.dp)
                    .testTag("sync-download-all"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.sync_download_missing))
            }
        }
        if (downloadReason != null && missingCount > 0) {
            Text(
                text = stringResource(downloadReason),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .testTag("sync-download-reason"),
            )
        }
    }
}

@Composable
private fun MissingFilterControls(
    filter: MissingFilter,
    onFilter: (MissingFilter) -> Unit,
    sort: MissingSort,
    onSort: (MissingSort) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LetheTextField(
            value = query,
            onValueChange = onQueryChange,
            label = stringResource(R.string.sync_missing_search),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sync-missing-search"),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MissingFilterChip(
                    text = stringResource(R.string.sync_missing_filter_all),
                    selected = filter == MissingFilter.All,
                    onClick = { onFilter(MissingFilter.All) },
                )
                MissingFilterChip(
                    text = stringResource(R.string.sync_missing_filter_tracks),
                    selected = filter == MissingFilter.Tracks,
                    onClick = { onFilter(MissingFilter.Tracks) },
                )
                MissingFilterChip(
                    text = stringResource(R.string.sync_missing_filter_covers),
                    selected = filter == MissingFilter.Covers,
                    onClick = { onFilter(MissingFilter.Covers) },
                )
                MissingFilterChip(
                    text = stringResource(R.string.sync_missing_filter_failed),
                    selected = filter == MissingFilter.Failed,
                    onClick = { onFilter(MissingFilter.Failed) },
                )
            }
            Box {
                TextButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.testTag("sync-missing-sort"),
                ) {
                    Text(
                        stringResource(
                            R.string.sync_missing_sort_label,
                            stringResource(missingSortLabel(sort)),
                        ),
                    )
                }
                LetheDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    MissingSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(missingSortLabel(option))) },
                            onClick = {
                                menuOpen = false
                                onSort(option)
                            },
                            modifier = Modifier.testTag("sync-missing-sort-${option.name.lowercase()}"),
                        )
                    }
                }
            }
        }
    }
}

private fun missingSortLabel(sort: MissingSort): Int = when (sort) {
    MissingSort.Default -> R.string.sync_missing_sort_default
    MissingSort.Title -> R.string.sync_missing_sort_title
    MissingSort.Size -> R.string.sync_missing_sort_size
}

@Composable
private fun MissingFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.background(colors.primary, shape)
                } else {
                    Modifier.glassTint(shape, showBorder = true)
                },
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.onPrimary else colors.textSecondary,
        )
    }
}

@Composable
private fun MissingBlobRow(
    ref: BlobRef,
    active: ActiveTransfer?,
    failed: TransferFailure?,
    downloadsRunning: Boolean,
    lowStorage: Boolean,
    downloadEnabled: Boolean,
    onDownload: () -> Unit,
    onExclude: (() -> Unit)?,
    onOpenAlbum: (() -> Unit)?,
) {
    val colors = LocalLetheColors.current
    var menuOpen by remember { mutableStateOf(false) }
    val stateText = when {
        active != null && active.bytesTotal > 0 -> stringResource(
            R.string.sync_missing_state_downloading,
            ((active.bytesDone * 100) / active.bytesTotal).toInt().coerceIn(0, 100),
        )
        active != null -> stringResource(R.string.sync_missing_state_starting)
        failed != null -> stringResource(R.string.sync_missing_state_failed)
        downloadsRunning -> stringResource(R.string.sync_missing_state_queued)
        lowStorage -> stringResource(R.string.sync_missing_state_blocked)
        else -> stringResource(R.string.sync_missing_state_waiting)
    }
    val stateColor = when {
        active != null -> colors.primary
        failed != null -> colors.error
        lowStorage && !downloadsRunning -> colors.warning
        else -> colors.textSecondary
    }
    val title = if (ref.kind == BlobKind.Audio) {
        ref.title?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.sync_missing_unknown_track)
    } else {
        stringResource(R.string.sync_missing_cover)
    }
    val subtitle = if (ref.kind == BlobKind.Audio) {
        metaLine(
            ref.artist,
            ref.album,
            ref.size.takeIf { size -> size > 0 }?.let { size -> FileSize.format(size) },
        )
    } else {
        metaLine(ref.title, ref.artist, ref.album)
    }
    val fraction = active?.let { transfer ->
        if (transfer.bytesTotal > 0) {
            (transfer.bytesDone.toFloat() / transfer.bytesTotal).coerceIn(0f, 1f)
        } else {
            null
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(colors.surface1, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(
                    if (ref.kind == BlobKind.Audio) {
                        R.drawable.ic_download
                    } else {
                        R.drawable.ic_artwork
                    },
                ),
                contentDescription = null,
                tint = when {
                    active != null -> colors.primary
                    failed != null -> colors.error
                    else -> colors.textSecondary
                },
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sync-missing-title"),
                )
                Text(
                    text = stateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = stateColor,
                    modifier = Modifier.testTag("sync-missing-state"),
                )
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (failed != null) {
                Text(
                    text = failed.error.toSetupError().message(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("sync-missing-error"),
                )
            }
            if (active != null) {
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = colors.primary,
                        trackColor = colors.surface3,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = colors.primary,
                        trackColor = colors.surface3,
                    )
                }
            }
        }
        IconButton(
            onClick = { menuOpen = true },
            modifier = Modifier.testTag("sync-missing-more-${ref.hash.take(8)}"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_more),
                contentDescription = stringResource(R.string.sync_missing_actions),
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        LetheDropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sync_missing_download_one)) },
                enabled = downloadEnabled,
                onClick = {
                    menuOpen = false
                    onDownload()
                },
                modifier = Modifier.testTag("sync-missing-download-${ref.hash.take(8)}"),
            )
            if (onOpenAlbum != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sync_missing_open_album)) },
                    onClick = {
                        menuOpen = false
                        onOpenAlbum()
                    },
                    modifier = Modifier.testTag("sync-missing-album-${ref.hash.take(8)}"),
                )
            }
            if (onExclude != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.sync_missing_exclude),
                            color = colors.error,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onExclude()
                    },
                    modifier = Modifier.testTag("sync-missing-exclude-${ref.hash.take(8)}"),
                )
            }
        }
    }
}
