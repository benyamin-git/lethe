package dev.benyamin.lethe.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SpacedColumnTest {

    @Test
    fun plentyOfRoomUsesTheMaximumGap() {
        assertEquals(
            32,
            sectionGapPx(
                viewportPx = 1_000,
                contentPx = 400,
                children = 5,
                minGapPx = 12,
                maxGapPx = 32,
            ),
        )
    }

    @Test
    fun tightRoomUsesTheMinimumGap() {
        assertEquals(
            12,
            sectionGapPx(
                viewportPx = 500,
                contentPx = 460,
                children = 5,
                minGapPx = 12,
                maxGapPx = 32,
            ),
        )
    }

    @Test
    fun overflowKeepsTheMinimumGap() {
        assertEquals(
            12,
            sectionGapPx(
                viewportPx = 400,
                contentPx = 500,
                children = 5,
                minGapPx = 12,
                maxGapPx = 32,
            ),
        )
    }

    @Test
    fun zeroOrOneChildHasNoGap() {
        assertEquals(
            0,
            sectionGapPx(
                viewportPx = 1_000,
                contentPx = 400,
                children = 0,
                minGapPx = 12,
                maxGapPx = 32,
            ),
        )
        assertEquals(
            0,
            sectionGapPx(
                viewportPx = 1_000,
                contentPx = 400,
                children = 1,
                minGapPx = 12,
                maxGapPx = 32,
            ),
        )
    }
}
