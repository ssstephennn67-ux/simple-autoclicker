package com.simple.autoclicker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickerGeometryTest {

    @Test
    fun clampTopLeft_insideBounds_unchanged() {
        val result = ClickerGeometry.clampTopLeft(
            x = 120,
            y = 340,
            viewW = 150,
            viewH = 150,
            screenW = 1080,
            screenH = 2400
        )
        assertEquals(PointI(120, 340), result)
    }

    @Test
    fun clampTopLeft_negativeValues_clampedToZero() {
        val result = ClickerGeometry.clampTopLeft(
            x = -45,
            y = -120,
            viewW = 150,
            viewH = 150,
            screenW = 1080,
            screenH = 2400
        )
        assertEquals(PointI(0, 0), result)
    }

    @Test
    fun clampTopLeft_overflowValues_clampedToScreenEdge() {
        val result = ClickerGeometry.clampTopLeft(
            x = 1050,
            y = 2500,
            viewW = 150,
            viewH = 200,
            screenW = 1080,
            screenH = 2400
        )
        assertEquals(PointI(930, 2200), result)
    }

    @Test
    fun clampTapPoint_clampsNegativeZeroAndOverflow() {
        assertEquals(
            PointFCompat(1f, 1f),
            ClickerGeometry.clampTapPoint(-25f, 0f, 1080, 2400)
        )
        assertEquals(
            PointFCompat(1078f, 2398f),
            ClickerGeometry.clampTapPoint(1080f, 3000f, 1080, 2400)
        )
        assertEquals(
            PointFCompat(540f, 1200f),
            ClickerGeometry.clampTapPoint(540f, 1200f, 1080, 2400)
        )
    }

    @Test
    fun avoidOverlapForFab_noOverlap_keepsPosition() {
        val result = ClickerGeometry.avoidOverlapForFab(
            fabX = 880,
            fabY = 1000,
            fabW = 168,
            fabH = 220,
            tapX = 200f,
            tapY = 400f,
            screenW = 1080,
            screenH = 2400,
            marginPx = 48
        )
        assertEquals(PointI(880, 1000), result)
    }

    @Test
    fun avoidOverlapForFab_overlapOnLeftHalf_nudgesRightWithoutOverlap() {
        val fabW = 168
        val fabH = 220
        val margin = 48
        val tapX = 120f
        val tapY = 1080f

        val result = ClickerGeometry.avoidOverlapForFab(
            fabX = 60,
            fabY = 1000,
            fabW = fabW,
            fabH = fabH,
            tapX = tapX,
            tapY = tapY,
            screenW = 1080,
            screenH = 2400,
            marginPx = margin
        )

        assertTrue(result.x > 540)
        assertTrue(result.x in 0..(1080 - fabW))
        assertTrue(result.y in 0..(2400 - fabH))
        assertFalse(ClickerGeometry.overlaps(result.x, result.y, fabW, fabH, tapX, tapY, margin))
    }

    @Test
    fun avoidOverlapForFab_overlapOnRightHalf_nudgesLeftWithoutOverlap() {
        val fabW = 168
        val fabH = 220
        val margin = 48
        val tapX = 950f
        val tapY = 1100f

        val result = ClickerGeometry.avoidOverlapForFab(
            fabX = 860,
            fabY = 1000,
            fabW = fabW,
            fabH = fabH,
            tapX = tapX,
            tapY = tapY,
            screenW = 1080,
            screenH = 2400,
            marginPx = margin
        )

        assertTrue(result.x < 540)
        assertTrue(result.x in 0..(1080 - fabW))
        assertTrue(result.y in 0..(2400 - fabH))
        assertFalse(ClickerGeometry.overlaps(result.x, result.y, fabW, fabH, tapX, tapY, margin))
    }

    @Test
    fun avoidOverlapForFab_tightScreenCenterTap_avoidsOverlapAndStaysInBounds() {
        val screenW = 600
        val screenH = 800
        val fabW = 168
        val fabH = 220
        val margin = 32
        val tapX = 300f
        val tapY = 400f

        val result = ClickerGeometry.avoidOverlapForFab(
            fabX = 220,
            fabY = 300,
            fabW = fabW,
            fabH = fabH,
            tapX = tapX,
            tapY = tapY,
            screenW = screenW,
            screenH = screenH,
            marginPx = margin
        )

        assertTrue(result.x in 0..(screenW - fabW))
        assertTrue(result.y in 0..(screenH - fabH))
        assertFalse(ClickerGeometry.overlaps(result.x, result.y, fabW, fabH, tapX, tapY, margin))
    }
}
