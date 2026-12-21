package dev.benyamin.lethe.ui.download

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.download.DownloadErrorKind
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.DownloadItemStatus
import dev.benyamin.lethe.data.download.PreviewKind
import dev.benyamin.lethe.data.download.YouTubeLinks
import dev.benyamin.lethe.data.download.ValidYouTubeLink
import dev.benyamin.lethe.ui.components.ArtworkImage
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.PanelRowPosition
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.accentPanel
import dev.benyamin.lethe.ui.theme.glassField
import dev.benyamin.lethe.ui.theme.glassPanel
import dev.benyamin.lethe.ui.theme.glassSub
import dev.benyamin.lethe.ui.theme.glassTint
import dev.benyamin.lethe.ui.theme.letheTextFieldColors
import dev.benyamin.lethe.ui.theme.letheTintColor
import java.util.Locale

@Composable
fun DownloadScreen(
    state: DownloadUiState,
    actions: DownloadActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    ChromeScreen(
        chrome = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = actions.back,
                    modifier = Modifier.testTag("download-back"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_back),
                        contentDescription = stringResource(R.string.detail_back),
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.download_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .semantics { heading() },
                )
            }
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("download-screen"),
    ) { topInset ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("download-list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 8.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.Top,
        ) {
            item(key = "link") {
                LinkSection(state = state, actions = actions)
            }
            item(key = "options") {
                OptionsSection(state = state, actions = actions)
            }
            when (val fetch = state.fetch) {
                DownloadFetchUi.Idle -> Unit
                DownloadFetchUi.Fetching -> item(key = "fetching") {
                    FetchingPanel(isPlaylist = YouTubeLinks.parse(state.link) is ValidYouTubeLink.Playlist)
                }
                is DownloadFetchUi.Preview -> previewItems(fetch.preview, actions)
                is DownloadFetchUi.Error -> Unit
            }
            if (state.active.isNotEmpty() || state.activeSummary != null) {
                item(key = "active") {
                    ActiveSection(state = state, actions = actions)
                }
            }
            val completion = state.completionSummary
            if (completion != null) {
                item(key = "completion") {
                    DownloadedSummary(completion)
                }
            }
            item(key = "recent") {
                RecentSection(state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun LinkSection(
    state: DownloadUiState,
    actions: DownloadActions,
) {
    val colors = LocalLetheColors.current
    val fetching = state.fetch is DownloadFetchUi.Fetching
    val error = (state.fetch as? DownloadFetchUi.Error)?.error
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.download_link_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.link,
                onValueChange = actions.setLink,
                modifier = Modifier
                    .weight(1f)
                    .testTag("download-link"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.download_link_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                trailingIcon = if (state.link.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = actions.clearLink,
                            modifier = Modifier.testTag("download-clear-link"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.download_clear_link),
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                isError = error != null,
                shape = RoundedCornerShape(6.dp),
                colors = letheTextFieldColors(),
            )
            Button(
                onClick = {
                    if (state.fetch is DownloadFetchUi.Error) {
                        actions.retryFetch()
                    } else {
                        actions.fetch()
                    }
                },
                enabled = state.link.isNotBlank() && !fetching,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("download-fetch"),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = letheTintColor(),
                    contentColor = colors.onSurface,
                    disabledContainerColor = if (fetching) {
                        letheTintColor()
                    } else {
                        letheTintColor().copy(alpha = letheTintColor().alpha * 0.38f)
                    },
                    disabledContentColor = if (fetching) {
                        colors.onSurface
                    } else {
                        colors.textSecondary.copy(alpha = 0.8f)
                    },
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (state.link.isNotBlank() || fetching) {
                        colors.outlineVariant
                    } else {
                        colors.outlineVariant.copy(alpha = 0.55f)
                    },
                ),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) {
                if (fetching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                        trackColor = colors.surface3,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.download_fetching))
                } else if (error != null) {
                    Icon(
                        painter = painterResource(R.drawable.ic_retry),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.download_try_again))
                } else {
                    Text(stringResource(R.string.download_fetch))
                }
            }
        }
        when {
            error != null -> Row(
                modifier = Modifier.padding(start = 2.dp, top = 6.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_alert),
                    contentDescription = null,
                    tint = colors.loss,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(14.dp),
                )
                Text(
                    text = downloadErrorText(error),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.loss,
                )
            }
            fetching -> Text(
                text = stringResource(
                    if (YouTubeLinks.parse(state.link) is ValidYouTubeLink.Playlist) {
                        R.string.download_link_fetching_playlist
                    } else {
                        R.string.download_link_fetching_video
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(start = 2.dp, top = 6.dp),
            )
            else -> Text(
                text = stringResource(R.string.download_link_helper),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(start = 2.dp, top = 6.dp),
            )
        }
    }
}

@Composable
private fun OptionsSection(
    state: DownloadUiState,
    actions: DownloadActions,
) {
    val colors = LocalLetheColors.current
    val summary = stringResource(
        R.string.download_options_summary,
        formatLongLabel(state.options.format),
        if (state.options.embedTags) {
            stringResource(R.string.download_options_embed)
        } else {
            stringResource(R.string.download_options_no_embed)
        },
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.download_section_options).uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier
                .padding(start = 2.dp, bottom = 6.dp)
                .semantics { heading() },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassSub(RoundedCornerShape(12.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("download-options-toggle")
                    .clickable(role = Role.Button, onClick = actions.toggleOptions)
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .glassTint(RoundedCornerShape(8.dp), showBorder = true),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sliders),
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.download_options_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_down),
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(if (state.optionsExpanded) 180f else 0f),
                )
            }
            if (state.optionsExpanded) {
                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.download_format_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .glassField(RoundedCornerShape(6.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DownloadFormat.entries.forEach { format ->
                            val selected = state.options.format == format
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (selected) colors.primary else Color.Transparent)
                                    .selectable(
                                        selected = selected,
                                        role = Role.RadioButton,
                                        onClick = { actions.setFormat(format) },
                                    )
                                    .testTag("download-format-${format.wireName}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = formatShortLabel(format),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) {
                                        colors.onPrimary
                                    } else {
                                        colors.textSecondary
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("download-embed-tags")
                            .toggleable(
                                value = state.options.embedTags,
                                role = Role.Switch,
                                onValueChange = actions.setEmbedTags,
                            )
                            .heightIn(min = 56.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.download_options_embed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.download_options_embed_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                        Switch(
                            checked = state.options.embedTags,
                            onCheckedChange = null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FetchingPanel(isPlaylist: Boolean) {
    val colors = LocalLetheColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .glassPanel(RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(20.dp),
                strokeWidth = 2.dp,
                color = colors.primary,
                trackColor = colors.surface3,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (isPlaylist) {
                            R.string.download_fetching_playlist_title
                        } else {
                            R.string.download_fetching_video_title
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(R.string.download_fetching_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        repeat(3) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(colors.surface3, RoundedCornerShape(8.dp)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(8.dp)
                            .background(colors.surface3, RoundedCornerShape(999.dp)),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(8.dp)
                            .background(colors.surface3, RoundedCornerShape(999.dp)),
                    )
                }
            }
        }
    }
}

private fun LazyListScope.previewItems(
    preview: PreviewUi,
    actions: DownloadActions,
) {
    val visibleEntries = if (preview.expanded) preview.entries else preview.entries.take(3)
    item(key = "preview-header") {
        PreviewHeaderPanel(preview = preview, actions = actions)
    }
    itemsIndexed(
        items = visibleEntries,
        key = { _, entry -> "preview-entry-${entry.youtubeId}" },
    ) { _, entry ->
        PreviewEntryRow(entry = entry, actions = actions)
    }
    item(key = "preview-footer") {
        PreviewFooterPanel(preview = preview, actions = actions)
    }
}

@Composable
private fun PreviewHeaderPanel(
    preview: PreviewUi,
    actions: DownloadActions,
) {
    val colors = LocalLetheColors.current
    val shape = segmentShape(PanelRowPosition.First)
    val meta = pluralStringResource(
        R.plurals.download_preview_meta,
        preview.entries.size,
        preview.entries.size,
        formatTotalDuration(preview.totalDurationMs),
    )
    val selectedText = if (preview.inLibraryCount > 0) {
        stringResource(
            R.string.download_preview_selected_with_library,
            preview.selectedCount,
            preview.entries.size,
            preview.inLibraryCount,
        )
    } else {
        stringResource(
            R.string.download_preview_selected,
            preview.selectedCount,
            preview.entries.size,
        )
    }
    val allSelectableSelected = preview.entries
        .filter { entry -> !entry.inLibrary }
        .let { selectable ->
            selectable.isNotEmpty() && selectable.all { entry -> entry.selected }
        }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .glassPanel(shape)
            .testTag("download-preview"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                artworkHash = null,
                title = preview.title,
                artist = preview.channel,
                modifier = Modifier.size(64.dp),
                shape = RoundedCornerShape(12.dp),
                tileColor = colors.primarySurface,
                borderColor = colors.primaryLine,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preview.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = preview.channel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                if (preview.skippedUnavailable > 0) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.download_preview_skipped_unavailable,
                            preview.skippedUnavailable,
                            preview.skippedUnavailable,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(
                onClick = actions.toggleSelectAll,
                modifier = Modifier.testTag("download-select-all"),
            ) {
                Text(
                    text = stringResource(
                        if (allSelectableSelected) {
                            R.string.download_deselect_all
                        } else {
                            R.string.download_select_all
                        },
                    ),
                )
            }
            Text(
                text = selectedText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun PreviewEntryRow(
    entry: PreviewEntryUi,
    actions: DownloadActions,
) {
    val colors = LocalLetheColors.current
    val shape = segmentShape(PanelRowPosition.Middle)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(shape, litTopEdge = false)
            .testTag("download-entry-${entry.youtubeId}")
            .toggleable(
                value = entry.selected,
                enabled = !entry.inLibrary,
                role = Role.Checkbox,
                onValueChange = { actions.toggleEntry(entry.youtubeId) },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (entry.inLibrary) 0.38f else 1f)
                .padding(start = 4.dp, end = 12.dp)
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(width = 40.dp, height = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                val checkboxModifier = if (entry.selected) {
                    Modifier.background(colors.primary, RoundedCornerShape(4.dp))
                } else {
                    Modifier.glassField(RoundedCornerShape(4.dp), showBorder = true)
                }
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .then(checkboxModifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (entry.selected) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            ArtworkImage(
                artworkHash = null,
                title = entry.title,
                artist = entry.artist,
                modifier = Modifier.size(32.dp),
                shape = RoundedCornerShape(7.dp),
                showBorder = true,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.inLibrary) {
                Text(
                    text = stringResource(R.string.download_in_library),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier
                        .glassTint(RoundedCornerShape(6.dp), showBorder = true)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Text(
                text = formatEntryDuration(entry.durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun PreviewFooterPanel(
    preview: PreviewUi,
    actions: DownloadActions,
) {
    val colors = LocalLetheColors.current
    val shape = segmentShape(PanelRowPosition.Last)
    val hasMore = preview.entries.size > 3
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(shape, litTopEdge = false),
    ) {
        if (hasMore) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("download-show-all")
                    .clickable(role = Role.Button, onClick = actions.toggleExpanded)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = if (preview.expanded) {
                        stringResource(R.string.download_show_less)
                    } else {
                        stringResource(R.string.download_show_all, preview.entries.size)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_down),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(if (preview.expanded) 180f else 0f),
                )
            }
            HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp),
        ) {
            Button(
                onClick = actions.startDownload,
                enabled = preview.selectedCount > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("download-start"),
                shape = RoundedCornerShape(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = pluralStringResource(
                        R.plurals.download_start_count,
                        preview.selectedCount,
                        preview.selectedCount,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ActiveSection(
    state: DownloadUiState,
    actions: DownloadActions,
) {
    val colors = LocalLetheColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.download_section_active).uppercase(Locale.ROOT),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .semantics { heading() },
            )
            TextButton(
                onClick = actions.cancelAll,
                modifier = Modifier.testTag("download-cancel-all"),
            ) {
                Text(
                    text = stringResource(R.string.download_cancel_all).uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .accentPanel()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val summary = state.activeSummary
            if (summary != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_download),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.download_active_title,
                            summary.total,
                            summary.total,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.download_percent, summary.progress),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                LinearProgressIndicator(
                    progress = { summary.progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = colors.primary,
                    trackColor = colors.surface3,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.download_active_meta,
                            summary.done,
                            summary.queued,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    val eta = summary.etaSeconds
                    if (eta != null) {
                        Text(
                            text = stringResource(
                                R.string.download_active_eta,
                                formatTotalDuration(eta * 1_000L),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
                HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
            }
            state.active.forEachIndexed { index, item ->
                ActiveItemRow(item = item, actions = actions)
                if (index < state.active.lastIndex) {
                    HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                }
            }
        }
    }
}

@Composable
private fun ActiveItemRow(
    item: DownloadItemUi,
    actions: DownloadActions,
) {
    val colors = LocalLetheColors.current
    val failed = item.status == DownloadItemStatus.Failed
    val queued = item.status == DownloadItemStatus.Queued
    val statusLabel = when (item.status) {
        DownloadItemStatus.Queued -> stringResource(R.string.download_status_queued)
        DownloadItemStatus.Downloading -> stringResource(R.string.download_status_downloading)
        DownloadItemStatus.Converting -> stringResource(R.string.download_status_converting)
        DownloadItemStatus.Importing -> stringResource(R.string.download_status_importing)
        DownloadItemStatus.Completed -> stringResource(R.string.download_status_importing)
        DownloadItemStatus.Failed -> stringResource(R.string.download_status_downloading)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download-active-row-${item.id}"),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            painter = painterResource(
                when {
                    failed -> R.drawable.ic_alert
                    queued -> R.drawable.ic_clock
                    else -> R.drawable.ic_download
                },
            ),
            contentDescription = null,
            tint = when {
                failed -> colors.loss
                queued -> colors.textSecondary
                else -> colors.primary
            },
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (failed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { actions.retryItem(item.id) },
                        modifier = Modifier.testTag("download-retry-${item.id}"),
                    ) {
                        Text(
                            text = stringResource(R.string.download_retry).uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Text(
                    text = downloadErrorText(item.error ?: DownloadErrorKind.Unknown),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.loss,
                )
            } else if (queued) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.download_row_sub, item.artist, statusLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.download_percent, item.progress),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { item.progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = colors.primary,
                    trackColor = colors.surface3,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.download_row_sub, item.artist, statusLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(
            onClick = { actions.cancelItem(item.id) },
            modifier = Modifier
                .size(48.dp)
                .testTag("download-cancel-${item.id}"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.download_cancel_item, item.title),
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun DownloadedSummary(summary: CompletionBatchUi) {
    val colors = LocalLetheColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .accentPanel()
            .padding(16.dp)
            .testTag("download-downloaded-summary"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.download_downloaded_label).uppercase(Locale.ROOT),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.download_downloaded_count,
                    summary.tracksAdded,
                    summary.tracksAdded,
                ),
                style = MaterialTheme.typography.titleLarge,
                color = colors.primary,
            )
            Text(
                text = stringResource(
                    if (summary.embedTags) {
                        R.string.download_downloaded_note_embedded
                    } else {
                        R.string.download_downloaded_note_plain
                    },
                    summary.title,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textBody,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_check_circle),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(24.dp),
        )
    }
}

@Composable
private fun RecentSection(
    state: DownloadUiState,
    actions: DownloadActions,
) {
    val colors = LocalLetheColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.download_section_recent).uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.semantics { heading() },
                )
                if (state.recent.isNotEmpty()) {
                    Text(
                        text = state.recent.size.toString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier
                            .glassTint(RoundedCornerShape(6.dp), showBorder = true)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (state.recent.isNotEmpty()) {
                TextButton(
                    onClick = actions.clearRecent,
                    modifier = Modifier.testTag("download-clear-recent"),
                ) {
                    Text(
                        text = stringResource(R.string.download_clear).uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        if (state.recent.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.download_recent_empty_title),
                body = stringResource(R.string.download_recent_empty_body),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassSub(RoundedCornerShape(12.dp)),
            ) {
                state.recent.forEachIndexed { index, recent ->
                    RecentRow(recent)
                    if (index < state.recent.lastIndex) {
                        HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentRow(recent: RecentDownloadUi) {
    val colors = LocalLetheColors.current
    val now = remember { System.currentTimeMillis() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download-recent-row-${recent.id}")
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ArtworkImage(
            artworkHash = recent.artworkHash,
            title = recent.title,
            artist = recent.artist,
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = recent.title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = recent.artist,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check_circle),
                contentDescription = null,
                tint = colors.profit,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = relativeTimeText(recent.completedAt, now),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun relativeTimeText(completedAt: Long, now: Long): String {
    val elapsed = (now - completedAt).coerceAtLeast(0L)
    val minutes = elapsed / 60_000L
    return when {
        elapsed < 60_000L -> stringResource(R.string.download_time_just_now)
        minutes < 60L -> {
            val count = minutes.toInt()
            pluralStringResource(R.plurals.download_time_minutes_ago, count, count)
        }
        minutes < 24L * 60L -> {
            val count = (minutes / 60L).toInt()
            pluralStringResource(R.plurals.download_time_hours_ago, count, count)
        }
        else -> stringResource(R.string.download_time_yesterday)
    }
}

@Composable
private fun downloadErrorText(kind: DownloadErrorKind): String = stringResource(
    when (kind) {
        DownloadErrorKind.Offline -> R.string.download_error_offline
        DownloadErrorKind.InvalidLink -> R.string.download_error_invalid_link
        DownloadErrorKind.Unavailable -> R.string.download_error_unavailable
        DownloadErrorKind.EmptyPlaylist -> R.string.download_error_empty_playlist
        DownloadErrorKind.AllInLibrary -> R.string.download_error_all_in_library
        DownloadErrorKind.Extraction -> R.string.download_error_extraction
        DownloadErrorKind.Conversion -> R.string.download_error_conversion
        DownloadErrorKind.Storage -> R.string.download_error_storage
        DownloadErrorKind.Duplicate -> R.string.download_error_duplicate
        DownloadErrorKind.Unknown -> R.string.download_error_unknown
    },
)

@Composable
private fun formatShortLabel(format: DownloadFormat): String = stringResource(
    when (format) {
        DownloadFormat.Mp3 -> R.string.download_format_mp3
        DownloadFormat.M4a -> R.string.download_format_m4a
        DownloadFormat.Opus -> R.string.download_format_opus
        DownloadFormat.Original -> R.string.download_format_original
    },
)

@Composable
private fun formatLongLabel(format: DownloadFormat): String = stringResource(
    when (format) {
        DownloadFormat.Mp3 -> R.string.download_format_mp3_long
        DownloadFormat.M4a -> R.string.download_format_m4a_long
        DownloadFormat.Opus -> R.string.download_format_opus_long
        DownloadFormat.Original -> R.string.download_format_original_long
    },
)

@Composable
private fun formatEntryDuration(durationMs: Long): String {
    if (durationMs <= 0L) {
        return stringResource(R.string.download_duration_unknown)
    }
    val totalSeconds = durationMs / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

private fun segmentShape(position: PanelRowPosition): Shape = when (position) {
    PanelRowPosition.Single -> RoundedCornerShape(12.dp)
    PanelRowPosition.First -> RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    PanelRowPosition.Middle -> RectangleShape
    PanelRowPosition.Last -> RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
}
