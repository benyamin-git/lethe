package dev.benyamin.lethe.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackControllerTest {

    @Test
    fun reorderStepsUseMoveMediaItemIndices() {
        assertEquals(
            listOf(2 to 0),
            reorderSteps(listOf("a", "b", "c"), listOf("c", "a", "b")),
        )
        assertEquals(
            listOf(1 to 0, 2 to 1),
            reorderSteps(listOf("a", "b", "c"), listOf("b", "c", "a")),
        )
        assertEquals(
            emptyList<Pair<Int, Int>>(),
            reorderSteps(listOf("a", "b"), listOf("a", "b")),
        )
    }

    @Test
    fun reorderStepsRejectADifferentQueue() {
        assertNull(reorderSteps(listOf("a", "b"), listOf("a")))
        assertNull(reorderSteps(listOf("a", "b"), listOf("a", "c")))
    }

    @Test
    fun reprepareNotificationOnlyForAnIdlePopulatedConnection() {
        assertTrue(
            shouldReprepareForNotification(
                connected = true,
                playbackState = Player.STATE_IDLE,
                mediaItemCount = 1,
                hasCurrentItem = true,
                hasError = false,
            ),
        )
    }

    @Test
    fun reprepareNotificationRejectsEveryOtherCase() {
        assertFalse(
            shouldReprepareForNotification(
                connected = false,
                playbackState = Player.STATE_IDLE,
                mediaItemCount = 1,
                hasCurrentItem = true,
                hasError = false,
            ),
        )
        listOf(
            Player.STATE_BUFFERING,
            Player.STATE_READY,
            Player.STATE_ENDED,
        ).forEach { state ->
            assertFalse(
                "state $state",
                shouldReprepareForNotification(
                    connected = true,
                    playbackState = state,
                    mediaItemCount = 1,
                    hasCurrentItem = true,
                    hasError = false,
                ),
            )
        }
        assertFalse(
            shouldReprepareForNotification(
                connected = true,
                playbackState = Player.STATE_IDLE,
                mediaItemCount = 0,
                hasCurrentItem = true,
                hasError = false,
            ),
        )
        assertFalse(
            shouldReprepareForNotification(
                connected = true,
                playbackState = Player.STATE_IDLE,
                mediaItemCount = 1,
                hasCurrentItem = false,
                hasError = false,
            ),
        )
        assertFalse(
            shouldReprepareForNotification(
                connected = true,
                playbackState = Player.STATE_IDLE,
                mediaItemCount = 1,
                hasCurrentItem = true,
                hasError = true,
            ),
        )
    }

    @Test
    fun togglePreparesOnlyWhenThePlayerIsIdle() {
        assertTrue(needsPrepareBeforePlay(Player.STATE_IDLE))
        assertFalse(needsPrepareBeforePlay(Player.STATE_READY))
        assertFalse(needsPrepareBeforePlay(Player.STATE_BUFFERING))
        assertFalse(needsPrepareBeforePlay(Player.STATE_ENDED))
    }
}
