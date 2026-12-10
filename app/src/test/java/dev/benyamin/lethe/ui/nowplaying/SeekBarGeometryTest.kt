package dev.benyamin.lethe.ui.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Test

class SeekBarGeometryTest {

    @Test
    fun zeroPutsTheCentreAtTheThumbRadius() {
        assertEquals(7f, thumbCenterPx(0f, widthPx = 100f, thumbDiameterPx = 14f), 0.001f)
    }

    @Test
    fun halfwayCentresTheThumbInTheTrack() {
        assertEquals(50f, thumbCenterPx(0.5f, widthPx = 100f, thumbDiameterPx = 14f), 0.001f)
    }

    @Test
    fun oneKeepsTheThumbRadiusFromTheEnd() {
        assertEquals(93f, thumbCenterPx(1f, widthPx = 100f, thumbDiameterPx = 14f), 0.001f)
    }

    @Test
    fun fractionsAreClampedAndSmallWidthsStillFollowTheFormula() {
        assertEquals(7f, thumbCenterPx(-0.5f, widthPx = 100f, thumbDiameterPx = 14f), 0.001f)
        assertEquals(93f, thumbCenterPx(1.5f, widthPx = 100f, thumbDiameterPx = 14f), 0.001f)
        assertEquals(5f, thumbCenterPx(0.5f, widthPx = 10f, thumbDiameterPx = 14f), 0.001f)
    }
}
