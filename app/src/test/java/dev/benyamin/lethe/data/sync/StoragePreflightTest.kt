package dev.benyamin.lethe.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoragePreflightTest {

    @Test
    fun aPlanThatFitsExactlyUnderTheMarginProceeds() {
        val preflight = StoragePreflight(FreeSpace { 0 })
        val needed = 100L * 1024 * 1024
        val free = needed + MIRROR_SAFETY_MARGIN_BYTES

        val assessment = preflight.assess(needed, free)

        assertTrue(assessment.canProceed)
        assertEquals(0, assessment.shortfallBytes)
        assertEquals(needed + MIRROR_SAFETY_MARGIN_BYTES, assessment.requiredBytes)
    }

    @Test
    fun oneByteBelowTheMarginStopsThePlan() {
        val preflight = StoragePreflight(FreeSpace { 0 })
        val needed = 100L * 1024 * 1024
        val free = needed + MIRROR_SAFETY_MARGIN_BYTES - 1

        val assessment = preflight.assess(needed, free)

        assertFalse(assessment.canProceed)
        assertEquals(1, assessment.shortfallBytes)
    }

    @Test
    fun anEmptyPlanStillNeedsRoomForPlayback() {
        val preflight = StoragePreflight(FreeSpace { 0 })

        val assessment = preflight.assess(0, MIRROR_SAFETY_MARGIN_BYTES - 10)

        assertFalse(assessment.canProceed)
        assertEquals(10, assessment.shortfallBytes)
    }

    @Test
    fun negativeEstimatesAreTreatedAsZero() {
        val preflight = StoragePreflight(FreeSpace { 0 })

        val assessment = preflight.assess(-5, MIRROR_SAFETY_MARGIN_BYTES)

        assertEquals(MIRROR_SAFETY_MARGIN_BYTES, assessment.requiredBytes)
        assertTrue(assessment.canProceed)
    }

    @Test
    fun freeSpaceComesFromTheSeam() {
        var free = 42L
        val preflight = StoragePreflight(FreeSpace { free })

        assertEquals(42L, preflight.freeBytes())
        free = 7L
        assertEquals(7L, preflight.freeBytes())
    }
}
