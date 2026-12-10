package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.playback.RepeatMode
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale

@Composable
fun TransportControls(
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onPrevious,
            modifier = Modifier
                .size(48.dp)
                .testTag("now-playing-previous"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_previous),
                contentDescription = stringResource(R.string.now_playing_previous),
                tint = colors.onSurface,
                modifier = Modifier.size(26.dp),
            )
        }

        FilledIconButton(
            onClick = onPlayPause,
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .size(56.dp)
                .testTag("now-playing-play-pause"),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
            ),
        ) {
            Icon(
                painter = painterResource(
                    if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                ),
                contentDescription = stringResource(
                    if (isPlaying) R.string.now_playing_pause else R.string.now_playing_play,
                ),
                modifier = Modifier.size(26.dp),
            )
        }

        IconButton(
            onClick = onNext,
            modifier = Modifier
                .size(48.dp)
                .testTag("now-playing-next"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_next),
                contentDescription = stringResource(R.string.now_playing_next),
                tint = colors.onSurface,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
fun PlaybackModeSelector(
    shuffle: Boolean,
    onToggleShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(6.dp)

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.now_playing_playback_mode).uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(shape)
                .border(1.dp, colors.outlineVariant, shape)
                .background(colors.surface2)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ModeOption(
                label = stringResource(R.string.now_playing_in_order),
                icon = painterResource(R.drawable.ic_queue),
                selected = !shuffle,
                onClick = { if (shuffle) onToggleShuffle() },
                modifier = Modifier
                    .weight(1f)
                    .testTag("now-playing-in-order"),
            )
            ModeOption(
                label = stringResource(R.string.now_playing_shuffle),
                icon = painterResource(R.drawable.ic_shuffle),
                selected = shuffle,
                onClick = { if (!shuffle) onToggleShuffle() },
                modifier = Modifier
                    .weight(1f)
                    .testTag("now-playing-shuffle"),
            )
        }
    }
}

@Composable
private fun ModeOption(
    label: String,
    icon: Painter,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val contentColor = if (selected) colors.onPrimary else colors.textSecondary

    Row(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) colors.primary else androidx.compose.ui.graphics.Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
fun SecondaryPlaybackActions(
    repeat: RepeatMode,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenTags: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val repeatIcon = when (repeat) {
        RepeatMode.Off -> R.drawable.ic_repeat_off
        RepeatMode.All -> R.drawable.ic_repeat_all
        RepeatMode.One -> R.drawable.ic_repeat_one
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        SecondaryAction(
            icon = painterResource(repeatIcon),
            label = stringResource(R.string.now_playing_repeat),
            onClick = onCycleRepeat,
            tint = if (repeat == RepeatMode.Off) colors.textSecondary else colors.onSurface,
            stateDescription = stringResource(
                when (repeat) {
                    RepeatMode.Off -> R.string.now_playing_repeat_off
                    RepeatMode.All -> R.string.now_playing_repeat_all
                    RepeatMode.One -> R.string.now_playing_repeat_one
                },
            ),
            modifier = Modifier.testTag("now-playing-repeat"),
        )
        SecondaryAction(
            icon = painterResource(R.drawable.ic_queue),
            label = stringResource(R.string.now_playing_queue),
            onClick = onOpenQueue,
            modifier = Modifier.testTag("now-playing-queue"),
        )
        SecondaryAction(
            icon = painterResource(R.drawable.ic_tag),
            label = stringResource(R.string.now_playing_tags),
            onClick = onOpenTags,
            modifier = Modifier.testTag("now-playing-tags"),
        )
    }
}

@Composable
private fun SecondaryAction(
    icon: Painter,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    stateDescription: String? = null,
) {
    val colors = LocalLetheColors.current
    val contentColor = tint ?: colors.textSecondary
    val description = stateDescription

    Column(
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .then(
                if (description != null) {
                    Modifier.semantics { this.stateDescription = description }
                } else {
                    Modifier
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

fun formatTime(positionMs: Long): String {
    val totalSeconds = positionMs.coerceAtLeast(0L) / 1_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}
