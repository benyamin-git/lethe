package dev.benyamin.lethe.ui.conflicts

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.ConflictType
import dev.benyamin.lethe.data.sync.ConflictUi
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun ConflictInboxScreen(
    state: ConflictInboxUiState,
    actions: ConflictInboxActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    ChromeScreen(
        chrome = { DetailChromeBar(onBack = actions.back) },
        modifier = modifier
            .fillMaxSize()
            .testTag("conflicts-screen"),
    ) { topInset ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("conflict-list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 8.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "header") {
                DetailHeaderContent(
                    title = stringResource(R.string.conflicts_title),
                    showArtwork = false,
                    horizontalPadding = 0.dp,
                )
            }
            when {
                !state.loaded -> item(key = "loading") {}
                state.conflicts.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        title = stringResource(R.string.conflicts_empty_title),
                        body = stringResource(R.string.conflicts_empty_body),
                        modifier = Modifier.padding(top = 32.dp),
                    )
                }
                else -> {
                    item(key = "intro") {
                        Text(
                            text = stringResource(R.string.conflicts_intro),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    }
                    item(key = "list") {
                        ListPanel(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                state.conflicts.forEachIndexed { index, conflict ->
                                    ConflictRow(
                                        conflict = conflict,
                                        onClick = { actions.open(conflict.id) },
                                    )
                                    if (index < state.conflicts.lastIndex) {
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
    }
}

@Composable
private fun ConflictRow(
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
    val type = conflictTypeLabel(conflict.type)
    val summary = conflictSummary(conflict)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("conflict-row-${conflict.id}"),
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
                text = type.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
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

@Composable
internal fun conflictTypeLabel(type: ConflictType): String = stringResource(
    when (type) {
        ConflictType.Track -> R.string.conflicts_track_type
        ConflictType.Playlist -> R.string.conflicts_playlist_type
    },
)

@Composable
internal fun conflictSummary(conflict: ConflictUi): String = when {
    conflict.serverDeleted && !conflict.mineDeleted ->
        stringResource(R.string.conflicts_deleted_elsewhere)
    conflict.mineDeleted -> stringResource(R.string.conflicts_deleted_here)
    conflict.playlistOrder != null -> stringResource(R.string.conflicts_order)
    else -> pluralStringResource(
        R.plurals.conflicts_field_count,
        conflict.fields.size,
        conflict.fields.size,
    )
}
