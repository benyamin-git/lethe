package dev.benyamin.lethe.ui.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Test

class NowPlayingLayoutTest {

    @Test
    fun widthLimitsArtworkWhenThereIsPlentyOfHeight() {
        val size = artworkSizePx(
            maxWidthPx = 328,
            viewportHeightPx = 700,
            fixedHeightPx = 300,
            gapPx = 16,
            slots = 3,
            minArtworkPx = 96,
        )
        assertEquals(328, size)
    }

    @Test
    fun heightLimitsArtworkWhenViewportIsTight() {
        val size = artworkSizePx(
            maxWidthPx = 328,
            viewportHeightPx = 560,
            fixedHeightPx = 300,
            gapPx = 16,
            slots = 3,
            minArtworkPx = 96,
        )
        assertEquals(212, size)
    }

    @Test
    fun artworkFloorSurvivesWhenFixedControlsOverflow() {
        val size = artworkSizePx(
            maxWidthPx = 328,
            viewportHeightPx = 340,
            fixedHeightPx = 300,
            gapPx = 16,
            slots = 3,
            minArtworkPx = 96,
        )
        assertEquals(96, size)
    }

    @Test
    fun narrowWidthStillRespectsMinimumWhenBelowFloor() {
        val size = artworkSizePx(
            maxWidthPx = 64,
            viewportHeightPx = 340,
            fixedHeightPx = 300,
            gapPx = 16,
            slots = 3,
            minArtworkPx = 96,
        )
        assertEquals(64, size)
    }
}
