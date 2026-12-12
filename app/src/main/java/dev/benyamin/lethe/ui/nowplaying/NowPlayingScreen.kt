package dev.benyamin.lethe.ui.nowplaying

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.ArtworkImage
import dev.benyamin.lethe.ui.components.PlaybackModeSelector
import dev.benyamin.lethe.ui.components.SecondaryPlaybackActions
import dev.benyamin.lethe.ui.components.SpacedColumn
import dev.benyamin.lethe.ui.components.TransportControls
import dev.benyamin.lethe.ui.components.formatTime
import dev.benyamin.lethe.ui.theme.GlassSurface
import dev.benyamin.lethe.ui.theme.LocalGlassEnabled
import dev.benyamin.lethe.ui.theme.LocalHazeState
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.LocalLetheDark
import dev.benyamin.lethe.ui.theme.LocalLetheSpacing
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.util.Locale

@Composable
fun NowPlayingScreen(
    state: NowPlayingUiState,
    actions: NowPlayingActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val view = LocalView.current

    DisposableEffect(view, state.keepScreenOn) {
        view.keepScreenOn = state.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    val glass = LocalGlassEnabled.current
    val hazeState = rememberHazeState()
    val track = state.track
    val hasBackdrop = glass && track != null

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("now-playing-screen"),
    ) {
        if (track != null && hasBackdrop) {
            NowPlayingBackdrop(track = track, hazeState = hazeState)
        }
        CompositionLocalProvider(LocalHazeState provides hazeState) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (hasBackdrop) Color.Transparent else colors.background),
            ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            solidColor = colors.surface1,
            border = false,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.now_playing_label).uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 56.dp)
                        .semantics { heading() },
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 4.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_down),
                        contentDescription = stringResource(R.string.now_playing_close),
                        tint = colors.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
        HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)

        if (track == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.now_playing_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            return@Column
        }

        Column(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val artworkSize = (maxWidth - 32.dp).coerceAtLeast(96.dp)
                val verticalPadding = 16.dp
                // The padding sits inside the scroll container, so the stack
                // must not add it to its own viewport again.
                val viewportHeight = (maxHeight - verticalPadding * 2)
                    .coerceAtLeast(0.dp)

                SpacedColumn(
                    viewportHeight = viewportHeight,
                    minGap = 12.dp,
                    maxGap = 32.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("now-playing-content")
                        .padding(horizontal = 16.dp, vertical = verticalPadding),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Artwork(
                            artworkHash = track.artworkHash,
                            title = track.title,
                            artist = track.artist,
                            modifier = Modifier.size(artworkSize),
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

                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        solidColor = colors.surface2,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SeekBar(
                                positionMs = state.positionMs,
                                durationMs = state.durationMs,
                                enabled = true,
                                onSeek = actions.seek,
                            )

                            TransportControls(
                                isPlaying = state.isPlaying,
                                onPlayPause = actions.playPause,
                                onNext = actions.next,
                                onPrevious = actions.previous,
                            )
                        }
                    }

                    PlaybackModeSelector(
                        shuffle = state.shuffle,
                        onToggleShuffle = actions.toggleShuffle,
                    )
                }
            }

            SecondaryPlaybackActions(
                repeat = state.repeat,
                onCycleRepeat = actions.cycleRepeat,
                onOpenQueue = actions.openQueue,
                onOpenTags = actions.openTags,
                modifier = Modifier.padding(
                    start = LocalLetheSpacing.current.lg,
                    end = LocalLetheSpacing.current.lg,
                    bottom = LocalLetheSpacing.current.sm,
                ),
            )
        }
    }
    }
    }
}

@Composable
private fun NowPlayingBackdrop(
    track: Track,
    hazeState: HazeState,
) {
    val colors = LocalLetheColors.current
    val dark = LocalLetheDark.current
    val scrim = if (dark) {
        Color.Black.copy(alpha = 0.66f)
    } else {
        Color(0xFFFCFBFE).copy(alpha = 0.70f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(hazeState)
            .clearAndSetSemantics { },
    ) {
        ArtworkImage(
            artworkHash = track.artworkHash,
            title = track.title,
            artist = track.artist,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.15f
                    scaleY = 1.15f
                },
            shape = RectangleShape,
            showBorder = false,
            tileColor = colors.surface2,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrim),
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
