package dev.benyamin.lethe.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.playback.RepeatMode
import dev.benyamin.lethe.ui.components.MiniPlayer
import dev.benyamin.lethe.ui.nowplaying.NowPlayingActions
import dev.benyamin.lethe.ui.nowplaying.NowPlayingScreen
import dev.benyamin.lethe.ui.nowplaying.NowPlayingUiState
import dev.benyamin.lethe.ui.nowplaying.SeekBar
import dev.benyamin.lethe.ui.queue.QueueActions
import dev.benyamin.lethe.ui.queue.QueueItemUi
import dev.benyamin.lethe.ui.queue.QueueScreen
import dev.benyamin.lethe.ui.queue.QueueUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun nowPlayingTogglesPlaybackAndPlaybackMode() {
        var playPauseCalls = 0
        var queueOpened = false
        var tagsOpened = false
        var shuffle = false
        var repeat = RepeatMode.Off
        val state = mutableStateOf(
            NowPlayingUiState(
                track = track(id = "t1", title = "Nightfall"),
                isPlaying = true,
                positionMs = 84_000L,
                durationMs = 222_000L,
            ),
        )

        compose.setContent {
            LetheTheme {
                NowPlayingScreen(
                    state = state.value,
                    actions = NowPlayingActions(
                        playPause = { playPauseCalls++ },
                        next = {},
                        previous = {},
                        seek = {},
                        toggleShuffle = {
                            shuffle = !shuffle
                            state.value = state.value.copy(shuffle = shuffle)
                        },
                        cycleRepeat = {
                            repeat = when (repeat) {
                                RepeatMode.Off -> RepeatMode.All
                                RepeatMode.All -> RepeatMode.One
                                RepeatMode.One -> RepeatMode.Off
                            }
                            state.value = state.value.copy(repeat = repeat)
                        },
                        openQueue = { queueOpened = true },
                        openTags = { tagsOpened = true },
                    ),
                    onClose = {},
                )
            }
        }

        compose.onNodeWithText("1:24").assertExists()
        compose.onNodeWithText("3:42").assertExists()
        compose.onNodeWithContentDescription("Pause").assertExists()

        compose.onNodeWithTag("now-playing-play-pause").performScrollTo().performClick()
        assertEquals(1, playPauseCalls)

        compose.onNodeWithTag("now-playing-shuffle").performScrollTo().performClick()
        assertTrue(shuffle)
        compose.onNodeWithTag("now-playing-shuffle").assertIsSelected()
        compose.onNodeWithTag("now-playing-in-order").assertIsNotSelected()

        val initialRepeatState = compose.onNodeWithTag("now-playing-repeat")
            .fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]
        assertEquals("Repeat off", initialRepeatState)
        compose.onNodeWithText("Repeat").assertExists()
        compose.onNodeWithTag("now-playing-share").assertDoesNotExist()

        compose.onNodeWithTag("now-playing-repeat").performClick()
        val allRepeatState = compose.onNodeWithTag("now-playing-repeat")
            .fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]
        assertEquals("Repeat all", allRepeatState)
        compose.onNodeWithText("Repeat").assertExists()

        compose.onNodeWithTag("now-playing-repeat").performClick()
        val oneRepeatState = compose.onNodeWithTag("now-playing-repeat")
            .fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]
        assertEquals("Repeat one", oneRepeatState)
        compose.onNodeWithText("Repeat").assertExists()

        compose.onNodeWithTag("now-playing-repeat").performClick()
        val offRepeatState = compose.onNodeWithTag("now-playing-repeat")
            .fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]
        assertEquals("Repeat off", offRepeatState)
        compose.onNodeWithText("Repeat").assertExists()

        compose.onNodeWithTag("now-playing-queue").performClick()
        assertTrue(queueOpened)

        compose.onNodeWithTag("now-playing-tags").performClick()
        assertTrue(tagsOpened)
    }

    @Test
    fun miniPlayerShowsTrackAndForwardsActions() {
        var opened = 0
        var played = 0
        var closed = 0

        compose.setContent {
            LetheTheme {
                MiniPlayer(
                    state = NowPlayingUiState(
                        track = track(id = "t1", title = "Nightfall"),
                        isPlaying = true,
                        positionMs = 60_000L,
                        durationMs = 240_000L,
                    ),
                    onOpen = { opened++ },
                    onPlayPause = { played++ },
                    onClose = { closed++ },
                )
            }
        }

        compose.onNodeWithTag("mini-player").assertExists()
        compose.onNodeWithText("Nightfall").assertExists()

        compose.onNodeWithTag("mini-player-open").performClick()
        assertEquals(1, opened)

        compose.onNodeWithTag("mini-player-play-pause").performClick()
        assertEquals(1, played)

        compose.onNodeWithTag("mini-player-queue").assertDoesNotExist()
        compose.onNodeWithTag("mini-player-stop").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun nowPlayingScrollsToReachEveryControlOnAShortScreen() {
        compose.setContent {
            LetheTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    NowPlayingScreen(
                        state = NowPlayingUiState(
                            track = track(
                                id = "t1",
                                title = "A Very Long Track Title That Wraps Twice",
                            ),
                            isPlaying = false,
                            positionMs = 0L,
                            durationMs = 240_000L,
                        ),
                        actions = NowPlayingActions(
                            playPause = {},
                            next = {},
                            previous = {},
                            seek = {},
                            toggleShuffle = {},
                            cycleRepeat = {},
                            openQueue = {},
                            openTags = {},
                        ),
                        onClose = {},
                    )
                }
            }
        }

        val nextBefore = compose.onNodeWithTag("now-playing-next").getUnclippedBoundsInRoot()
        assertTrue("next before ${nextBefore.bottom}", nextBefore.bottom > 640.dp)

        listOf(
            "now-playing-seek",
            "now-playing-shuffle",
            "now-playing-play-pause",
            "now-playing-next",
        ).forEach { tag ->
            compose.onNodeWithTag(tag).performScrollTo()
            compose.onNodeWithTag(tag).assertExists()
        }

        val nextAfter = compose.onNodeWithTag("now-playing-next").getUnclippedBoundsInRoot()
        assertTrue("next after ${nextAfter.bottom}", nextAfter.bottom <= 640.dp)
    }

    @Test
    fun nowPlayingDoesNotScrollWhenTheContentFits() {
        compose.setContent {
            LetheTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 900.dp)) {
                    NowPlayingScreen(
                        state = NowPlayingUiState(
                            track = track(id = "t1", title = "Nightfall"),
                            isPlaying = false,
                            positionMs = 0L,
                            durationMs = 240_000L,
                        ),
                        actions = NowPlayingActions(
                            playPause = {},
                            next = {},
                            previous = {},
                            seek = {},
                            toggleShuffle = {},
                            cycleRepeat = {},
                            openQueue = {},
                            openTags = {},
                        ),
                        onClose = {},
                    )
                }
            }
        }

        val range = compose.onNodeWithTag("now-playing-content")
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(0f, range.maxValue(), 0.001f)
    }

    @Test
    fun seekBarPublishesTheDraggedPosition() {
        var seeked = -1L
        compose.setContent {
            LetheTheme {
                SeekBar(
                    positionMs = 10_000L,
                    durationMs = 100_000L,
                    enabled = true,
                    onSeek = { seeked = it },
                )
            }
        }

        compose.onNodeWithTag("now-playing-seek")
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(50_000f)
            }

        val rangeInfo = compose.onNodeWithTag("now-playing-seek")
            .fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0f, rangeInfo.range.start, 0.001f)
        assertEquals(100_000f, rangeInfo.range.endInclusive, 0.001f)

        compose.runOnIdle { assertEquals(50_000L, seeked) }
    }

    @Test
    fun miniPlayerHidesWithoutATrack() {
        compose.setContent {
            LetheTheme {
                MiniPlayer(
                    state = NowPlayingUiState(),
                    onOpen = {},
                    onPlayPause = {},
                    onClose = {},
                )
            }
        }

        compose.onNodeWithTag("mini-player").assertDoesNotExist()
    }

    @Test
    fun tappingAQueueItemMakesItCurrent() {
        val first = track(id = "t1", title = "Nightfall")
        val second = track(id = "t2", title = "Glass Harbor")
        val state = mutableStateOf(
            QueueUiState(
                items = listOf(
                    QueueItemUi(itemId = "q1", track = first, isCurrent = true),
                    QueueItemUi(itemId = "q2", track = second, isCurrent = false),
                ),
                currentIndex = 0,
                isPlaying = true,
            ),
        )
        var selected: String? = null

        compose.setContent {
            LetheTheme {
                QueueScreen(
                    state = state.value,
                    actions = QueueActions(
                        select = { itemId ->
                            selected = itemId
                            state.value = state.value.copy(
                                items = state.value.items.map { item ->
                                    item.copy(isCurrent = item.itemId == itemId)
                                },
                                currentIndex = state.value.items.indexOfFirst {
                                    it.itemId == itemId
                                },
                            )
                        },
                    ),
                )
            }
        }

        compose.onNodeWithTag("queue-item-q1").assertIsSelected()

        compose.onNodeWithTag("queue-item-q2").performClick()
        assertEquals("q2", selected)
        compose.onNodeWithTag("queue-item-q2").assertIsSelected()
        compose.onNodeWithTag("queue-item-q1").assertIsNotSelected()
        compose.onNodeWithTag("queue-now-playing-title").assertTextEquals("Glass Harbor")
    }

    @Test
    fun emptyQueueShowsTheEmptyState() {
        compose.setContent {
            LetheTheme {
                QueueScreen(
                    state = QueueUiState(),
                    actions = QueueActions(select = {}),
                )
            }
        }

        compose.onNodeWithText("The queue is empty").assertExists()
    }

    @Test
    fun nowPlayingKeepsTheScreenOnOnlyWhenEnabled() {
        var keepScreenOn by mutableStateOf(true)
        var screenView: android.view.View? = null

        compose.setContent {
            LetheTheme {
                val view = LocalView.current
                SideEffect { screenView = view }
                NowPlayingScreen(
                    state = NowPlayingUiState(
                        track = track(id = "t1", title = "Nightfall"),
                        keepScreenOn = keepScreenOn,
                    ),
                    actions = NowPlayingActions(
                        playPause = {},
                        next = {},
                        previous = {},
                        seek = {},
                        toggleShuffle = {},
                        cycleRepeat = {},
                        openQueue = {},
                        openTags = {},
                    ),
                    onClose = {},
                )
            }
        }

        compose.waitForIdle()
        assertTrue(screenView!!.keepScreenOn)

        keepScreenOn = false
        compose.waitForIdle()
        assertFalse(screenView!!.keepScreenOn)
    }

    private fun track(
        id: String,
        title: String,
        artist: String = "Aria Dial",
        album: String = "Glass Harbor",
        durationMs: Long = 222_000L,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Dream Pop",
        composer = null,
        comment = null,
        durationMs = durationMs,
        format = AudioFormat.Flac,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "$title.flac",
        filePath = "/tmp/$title.flac",
        fileSize = 1L,
        blobHash = id.padStart(64, '0'),
        artworkHash = null,
        addedAt = 1L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )
}
