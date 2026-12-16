package dev.benyamin.lethe.ui.nowplaying

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.playback.RepeatMode
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.PlaybackModeSelector
import dev.benyamin.lethe.ui.components.TransportControls
import dev.benyamin.lethe.ui.components.formatTime
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.glassPanel

@Composable
fun NowPlayingScreen(
    state: NowPlayingUiState,
    actions: NowPlayingActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val view = LocalView.current

    DisposableEffect(view, state.keepScreenOn) {
        view.keepScreenOn = state.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    val track = state.track

    ChromeScreen(
        chrome = { NowPlayingHeader() },
        modifier = modifier.testTag("now-playing-screen"),
    ) { topInset ->
        if (track == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = topInset + 16.dp,
                        bottom = 16.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.now_playing_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val horizontalPadding = 16.dp
                val verticalPadding = 16.dp
                val viewportHeight = (
                    maxHeight - topInset - verticalPadding * 2
                    ).coerceAtLeast(0.dp)

                NowPlayingFitColumn(
                    viewportHeight = viewportHeight,
                    gap = 16.dp,
                    minArtwork = 96.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .testTag("now-playing-content")
                        .padding(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            top = topInset + verticalPadding,
                            bottom = verticalPadding,
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("now-playing-artwork"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Artwork(
                            artworkHash = track.artworkHash,
                            title = track.title,
                            artist = track.artist,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = colors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    R.string.now_playing_byline,
                                    track.artist,
                                    track.album,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = actions.openTags,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("now-playing-tags"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_tag),
                                contentDescription = stringResource(R.string.now_playing_tags),
                                tint = colors.textSecondary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        IconButton(
                            onClick = { actions.toggleFavourite(!track.favourite) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("now-playing-favourite"),
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (track.favourite) {
                                        R.drawable.ic_heart_filled
                                    } else {
                                        R.drawable.ic_heart
                                    },
                                ),
                                contentDescription = stringResource(
                                    if (track.favourite) {
                                        R.string.favourite_remove
                                    } else {
                                        R.string.favourite_add
                                    },
                                ),
                                tint = if (track.favourite) {
                                    colors.primary
                                } else {
                                    colors.textSecondary
                                },
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SeekBar(
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            enabled = true,
                            onSeek = actions.seek,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spacer(modifier = Modifier.size(48.dp))
                            TransportControls(
                                isPlaying = state.isPlaying,
                                onPlayPause = actions.playPause,
                                onNext = actions.next,
                                onPrevious = actions.previous,
                                modifier = Modifier.weight(1f),
                            )
                            RepeatDockButton(
                                repeat = state.repeat,
                                onClick = actions.cycleRepeat,
                            )
                        }
                    }

                    PlaybackModeSelector(
                        shuffle = state.shuffle,
                        onToggleShuffle = actions.toggleShuffle,
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingHeader() {
    val colors = LocalLetheColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp)
            .testTag("now-playing-header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.now_playing_label),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun RepeatDockButton(
    repeat: RepeatMode,
    onClick: () -> Unit,
) {
    val colors = LocalLetheColors.current
    val repeatIcon = when (repeat) {
        RepeatMode.Off -> R.drawable.ic_repeat_off
        RepeatMode.All -> R.drawable.ic_repeat_all
        RepeatMode.One -> R.drawable.ic_repeat_one
    }
    val description = stringResource(
        when (repeat) {
            RepeatMode.Off -> R.string.now_playing_repeat_off
            RepeatMode.All -> R.string.now_playing_repeat_all
            RepeatMode.One -> R.string.now_playing_repeat_one
        },
    )

    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .semantics { stateDescription = description }
            .testTag("now-playing-repeat"),
    ) {
        Icon(
            painter = painterResource(repeatIcon),
            contentDescription = stringResource(R.string.now_playing_repeat),
            tint = if (repeat == RepeatMode.Off) colors.textSecondary else colors.onSurface,
            modifier = Modifier.size(24.dp),
        )
    }
}

internal fun thumbCenterPx(
    fraction: Float,
    widthPx: Float,
    thumbDiameterPx: Float,
): Float = thumbDiameterPx / 2f +
    fraction.coerceIn(0f, 1f) * (widthPx - thumbDiameterPx)

@Composable
fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    var dragging by remember { mutableStateOf(false) }
    val range = durationMs.coerceAtLeast(1L).toFloat()
    val sliderState = remember(range) {
        SliderState(
            value = positionMs.toFloat().coerceIn(0f, range),
            steps = 0,
            trackRange = 0f..range,
        )
    }

    LaunchedEffect(positionMs, range) {
        if (!dragging) {
            sliderState.value = positionMs.toFloat().coerceIn(0f, range)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            state = sliderState,
            onValueChange = { value ->
                dragging = true
                // The SliderState overload does not move the thumb on its own.
                sliderState.value = value
            },
            onValueChangeFinished = {
                dragging = false
                onSeek(sliderState.value.toLong())
            },
            enabled = enabled && durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.surface3,
                disabledThumbColor = colors.textSecondary,
                disabledActiveTrackColor = colors.textSecondary,
                disabledInactiveTrackColor = colors.surface3,
            ),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(if (enabled) colors.primary else colors.textSecondary),
                )
            },
            track = { trackState ->
                val fraction = trackState.coercedValueAsFraction
                val activeColor = if (enabled) colors.primary else colors.textSecondary
                val gapRadius = 10.dp
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                ) {
                    val centerY = size.height / 2f
                    val centerX = thumbCenterPx(
                        fraction = fraction,
                        widthPx = size.width,
                        thumbDiameterPx = 14.dp.toPx(),
                    )
                    drawLine(
                        color = colors.surface3,
                        start = Offset(0f, centerY),
                        end = Offset(size.width, centerY),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = activeColor,
                        start = Offset(0f, centerY),
                        end = Offset(centerX, centerY),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round,
                    )
                    val gapPx = gapRadius.toPx()
                    drawLine(
                        color = colors.background,
                        start = Offset(centerX - gapPx, centerY),
                        end = Offset(centerX + gapPx, centerY),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round,
                    )
                }
            },
            modifier = Modifier.testTag("now-playing-seek"),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTime(if (dragging) sliderState.value.toLong() else positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
            Text(
                text = formatTime(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
        }
    }
}
