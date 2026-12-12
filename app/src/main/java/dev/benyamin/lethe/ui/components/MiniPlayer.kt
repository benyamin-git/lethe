package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RectangleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.nowplaying.NowPlayingUiState
import dev.benyamin.lethe.ui.theme.GlassSurface
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun MiniPlayer(
    state: NowPlayingUiState,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.track ?: return
    val colors = LocalLetheColors.current
    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RectangleShape,
        solidColor = colors.surface1,
        border = false,
    ) {
        Column(modifier = Modifier.testTag("mini-player")) {
            LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            color = colors.primary,
            trackColor = colors.surface3,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(
                        onClickLabel = stringResource(R.string.mini_player_open),
                        onClick = onOpen,
                    )
                    .testTag("mini-player-open")
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(
                    artworkHash = track.artworkHash,
                    title = track.title,
                    artist = track.artist,
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(8.dp),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp, end = 4.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onPlayPause,
                modifier = Modifier.testTag("mini-player-play-pause"),
            ) {
                Icon(
                    painter = painterResource(
                        if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    ),
                    contentDescription = stringResource(
                        if (state.isPlaying) R.string.now_playing_pause else R.string.now_playing_play,
                    ),
                    tint = colors.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .testTag("mini-player-stop"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.mini_player_stop),
                    tint = colors.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        }
    }
}
