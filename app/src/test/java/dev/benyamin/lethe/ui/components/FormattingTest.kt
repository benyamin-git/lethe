package dev.benyamin.lethe.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattingTest {

    @Test
    fun countsUseGroupedDigits() {
        assertEquals("0", formatCount(0))
        assertEquals("12", formatCount(12))
        assertEquals("1,284", formatCount(1_284))
        assertEquals("1,000,000", formatCount(1_000_000))
    }

    @Test
    fun durationsUseCompactTotals() {
        assertEquals("0s", formatTotalDuration(0))
        assertEquals("24 min", formatTotalDuration(24 * 60_000L))
        assertEquals("1h 42m", formatTotalDuration(102 * 60_000L))
    }
}
