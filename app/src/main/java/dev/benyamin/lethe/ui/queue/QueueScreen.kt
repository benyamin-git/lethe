package dev.benyamin.lethe.ui.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.formatTime
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale

@Composable
fun QueueScreen(
    state: QueueUiState,
    actions: QueueActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val current = state.items.firstOrNull { it.isCurrent }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("queue-screen"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.queue_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            IconButton(
                onClick = actions.close,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 4.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.queue_back),
                    tint = colors.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (current != null) {
                CurrentTrackPanel(
                    item = current,
                    isPlaying = state.isPlaying,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.queue_next_up).uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = state.items.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                    )
                }
            }

            if (state.items.isEmpty()) {
                Text(
                    text = stringResource(R.string.queue_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(12.dp))
                        .background(colors.surface2),
                ) {
                    state.items.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(
                                color = colors.outlineSoft,
                                thickness = 1.dp,
                            )
                        }
                        QueueRow(
                            item = item,
                            onClick = { actions.select(item.itemId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrentTrackPanel(
    item: QueueItemUi,
    isPlaying: Boolean,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.primarySurface)
            .border(1.dp, colors.primaryLine, shape)
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.queue_now_playing).uppercase(Locale.ROOT),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
            )
            Text(
                text = item.track.title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("queue-now-playing-title"),
            )
            Text(
                text = stringResource(
                    R.string.now_playing_byline,
                    item.track.artist,
                    item.track.album,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, colors.primaryLine, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(colors.primary, RoundedCornerShape(999.dp)),
            )
            Text(
                text = stringResource(
                    if (isPlaying) R.string.queue_playing else R.string.queue_paused,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItemUi,
    onClick: () -> Unit,
) {
    val colors = LocalLetheColors.current
    val titleColor = if (item.isCurrent) colors.primary else colors.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (item.isCurrent) colors.primarySurface else colors.surface2)
            .selectable(
                selected = item.isCurrent,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("queue-item-${item.itemId}")
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            artworkHash = item.track.artworkHash,
            title = item.track.title,
            artist = item.track.artist,
            modifier = Modifier.size(44.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.isCurrent) {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(6.dp)
                            .background(colors.primary, RoundedCornerShape(999.dp)),
                    )
                }
                Text(
                    text = item.track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(
                    R.string.now_playing_byline,
                    item.track.artist,
                    item.track.album,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatTime(item.track.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
