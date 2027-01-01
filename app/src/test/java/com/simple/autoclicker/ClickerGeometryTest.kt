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

    @Test
    fun generateRandomSwipe_centerAnchor_staysSafeAndCoversAllQuadrants() {
        val screenW = 1080
        val screenH = 2400
        val edgeMargin = 108f
        val vertMargin = 168f
        val minX = edgeMargin
        val maxX = screenW - edgeMargin
        val minY = vertMargin
        val maxY = screenH - vertMargin
        val rng = kotlin.random.Random(42)
        val quadrants = mutableSetOf<Int>()

        repeat(100) {
            val seg = ClickerGeometry.generateRandomSwipe(
                anchorX = 540f,
                anchorY = 1200f,
                screenW = screenW,
                screenH = screenH,
                distancePercent = 30,
                edgeMarginPx = edgeMargin,
                verticalMarginPx = vertMargin,
                startJitterPx = 42f,
                random = rng
            )
            assertTrue(seg.startX in minX..maxX)
            assertTrue(seg.startY in minY..maxY)
            assertTrue(seg.endX in minX..maxX)
            assertTrue(seg.endY in minY..maxY)
            val dx = seg.endX - seg.startX
            val dy = seg.endY - seg.startY
            val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble())
            assertTrue("Expected meaningful swipe distance, got $dist", dist >= 180.0)
            val q = (if (dx >= 0f) 0 else 1) + (if (dy >= 0f) 0 else 2)
            quadrants.add(q)
        }

        assertEquals(setOf(0, 1, 2, 3), quadrants)
    }

    @Test
    fun generateRandomSwipe_extremeCorners_clampsAndPullsInward() {
        val screenW = 1080
        val screenH = 2400
        val edgeMargin = 108f
        val vertMargin = 168f
        val rng = kotlin.random.Random(1234)

        val corners = listOf(0f to 0f, 1080f to 2400f)
        for ((ax, ay) in corners) {
            repeat(25) {
                val seg = ClickerGeometry.generateRandomSwipe(
                    anchorX = ax,
                    anchorY = ay,
                    screenW = screenW,
                    screenH = screenH,
                    distancePercent = 35,
                    edgeMarginPx = edgeMargin,
                    verticalMarginPx = vertMargin,
                    startJitterPx = 42f,
                    random = rng
                )
                assertTrue(seg.startX in edgeMargin..(screenW - edgeMargin))
                assertTrue(seg.startY in vertMargin..(screenH - vertMargin))
                assertTrue(seg.endX in edgeMargin..(screenW - edgeMargin))
                assertTrue(seg.endY in vertMargin..(screenH - vertMargin))
                val dist = kotlin.math.hypot(
                    (seg.endX - seg.startX).toDouble(),
                    (seg.endY - seg.startY).toDouble()
                )
                assertTrue("Corner swipe too short: $dist", dist >= 200.0)
            }
        }
    }

    @Test
    fun generateDirectedSwipe_preservesAngleAndBoundsFromEdgesAndCorners() {
        val screenW = 1080
        val screenH = 2400
        val edgeMargin = 108f
        val vertMargin = 168f
        val anchors = listOf(
            540f to 1200f,
            108f to 1200f,
            972f to 1200f,
            0f to 0f,
            1080f to 2400f
        )
        val anglesDeg = listOf(0.0, 45.0, 90.0, 135.0, 180.0, -45.0, -90.0, -135.0)

        for ((ax, ay) in anchors) {
            for (deg in anglesDeg) {
                val targetRad = Math.toRadians(deg).toFloat()
                val seg = ClickerGeometry.generateDirectedSwipe(
                    anchorX = ax,
                    anchorY = ay,
                    pullAngleRad = targetRad,
                    screenW = screenW,
                    screenH = screenH,
                    distancePercent = 30,
                    edgeMarginPx = edgeMargin,
                    verticalMarginPx = vertMargin
                )
                assertTrue(seg.startX in edgeMargin..(screenW - edgeMargin))
                assertTrue(seg.startY in vertMargin..(screenH - vertMargin))
                assertTrue(seg.endX in edgeMargin..(screenW - edgeMargin))
                assertTrue(seg.endY in vertMargin..(screenH - vertMargin))
                val dist = kotlin.math.hypot(
                    (seg.endX - seg.startX).toDouble(),
                    (seg.endY - seg.startY).toDouble()
                )
                assertTrue("Expected full swipe distance >= 300px, got $dist", dist >= 300.0)
                var diffDeg = Math.toDegrees((seg.angleRad - targetRad).toDouble())
                while (diffDeg > 180.0) diffDeg -= 360.0
                while (diffDeg <= -180.0) diffDeg += 360.0
                assertTrue(
                    "Angle bent too much at ($ax,$ay) deg=$deg: diff=$diffDeg",
                    kotlin.math.abs(diffDeg) <= 1.5
                )
            }
        }
    }
}
