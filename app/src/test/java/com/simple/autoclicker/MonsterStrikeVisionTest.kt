package com.simple.autoclicker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

class MonsterStrikeVisionTest {

    private fun packRgb(r: Int, g: Int, b: Int): Int {
        return (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    private fun fillBg(pixels: IntArray, w: Int, h: Int, color: Int) {
        for (i in 0 until w * h) pixels[i] = color
    }

    private fun drawHpBar(pixels: IntArray, w: Int, hpY: Int) {
        val xStart = (0.18f * w).toInt()
        val xEnd = (0.92f * w).toInt()
        val hpColor = packRgb(40, 220, 70)
        for (y in (hpY - 2)..(hpY + 2)) {
            for (x in xStart..xEnd) {
                pixels[y * w + x] = hpColor
            }
        }
    }

    private fun drawSpritePattern(
        pixels: IntArray,
        w: Int,
        h: Int,
        cx: Int,
        cy: Int,
        radius: Int,
        style: Int
    ) {
        val rSq = radius * radius
        for (dy in -radius..radius) {
            for (dx in -radius..radius) {
                if (dx * dx + dy * dy > rSq) continue
                val px = cx + dx
                val py = cy + dy
                if (px !in 0 until w || py !in 0 until h) continue
                val nx = dx.toFloat() / radius
                val ny = dy.toFloat() / radius
                val color = when (style) {
                    0 -> if (nx < 0f && ny < 0f) packRgb(240, 40, 40)
                    else if (nx >= 0f && ny >= 0f) packRgb(250, 210, 40)
                    else packRgb(100, 10, 20)

                    1 -> if (ny < -0.1f) packRgb(30, 120, 250)
                    else if (nx < 0f) packRgb(230, 245, 255)
                    else packRgb(20, 40, 140)

                    2 -> if (kotlin.math.abs(nx) < 0.4f) packRgb(40, 230, 90)
                    else if (ny > 0f) packRgb(220, 250, 60)
                    else packRgb(20, 80, 40)

                    else -> if ((dx + dy) > 0) packRgb(230, 60, 220)
                    else if (nx > 0f) packRgb(255, 230, 120)
                    else packRgb(70, 20, 100)
                }
                pixels[py * w + px] = color
            }
        }
    }

    private fun drawCardBorder(pixels: IntArray, w: Int, h: Int, cx: Int, cy: Int, r: Int, active: Boolean) {
        val inner = (r * 1.15f).roundToInt()
        val outer = (r * 1.65f).roundToInt()
        val color = if (active) packRgb(255, 225, 60) else packRgb(35, 35, 45)
        for (y in (cy - outer)..(cy + outer)) {
            for (x in (cx - outer)..(cx + outer)) {
                if (x !in 0 until w || y !in 0 until h) continue
                val maxD = maxOf(kotlin.math.abs(x - cx), kotlin.math.abs(y - cy))
                if (maxD in inner..outer) {
                    pixels[y * w + x] = color
                }
            }
        }
    }

    private fun drawArenaTurnRing(pixels: IntArray, w: Int, h: Int, cx: Int, cy: Int, r: Int) {
        val innerSq = (r * 1.10f) * (r * 1.10f)
        val outerSq = (r * 1.48f) * (r * 1.48f)
        val outerInt = (r * 1.50f).roundToInt()
        val glowColor = packRgb(255, 230, 65)
        for (y in (cy - outerInt)..(cy + outerInt)) {
            for (x in (cx - outerInt)..(cx + outerInt)) {
                if (x !in 0 until w || y !in 0 until h) continue
                val dSq = ((x - cx) * (x - cx) + (y - cy) * (y - cy)).toFloat()
                if (dSq in innerSq..outerSq) {
                    pixels[y * w + x] = glowColor
                }
            }
        }
    }

    private fun angleDiffDeg(aRad: Float, bRad: Float): Double {
        var diff = Math.toDegrees((aRad - bRad).toDouble())
        while (diff > 180.0) diff -= 360.0
        while (diff <= -180.0) diff += 360.0
        return abs(diff)
    }

    @Test
    fun analyzeFrame_distinctTeam_aimsAtNearestTeammateAndPullsOpposite() {
        val w = 270
        val h = 540
        val pixels = IntArray(w * h)
        fillBg(pixels, w, h, packRgb(45, 55, 70))

        val hpY = 420
        drawHpBar(pixels, w, hpY)
        val r = (0.052f * w).toInt()
        val cardCy = (hpY + 0.135f * w).toInt()

        // Draw 4 bottom distinct ally portraits; slot 1 highlighted as active turn
        for (slot in 0..3) {
            val cx = (((slot + 0.5f) * w) / 4f).roundToInt()
            drawCardBorder(pixels, w, h, cx, cardCy, r, active = (slot == 1))
            drawSpritePattern(pixels, w, h, cx, cardCy, r, style = slot)
        }

        // Draw 4 matching circular sprites on battle arena
        // Active slot 1 at (90, 220), nearest teammate slot 2 at (160, 220) -> shotAngle ≈ 0°, pullAngle ≈ 180°
        val positions = arrayOf(
            210 to 320, // slot 0 (far)
            90 to 220,  // slot 1 (ACTIVE)
            160 to 220, // slot 2 (NEAREST teammate, dist = 70)
            60 to 120   // slot 3 (dist ≈ 104)
        )
        for (slot in 0..3) {
            val (px, py) = positions[slot]
            if (slot == 1) drawArenaTurnRing(pixels, w, h, px, py, r)
            drawSpritePattern(pixels, w, h, px, py, r, style = slot)
        }

        val aim = MonsterStrikeVision.analyzeFrame(pixels, w, h)
        assertNotNull("Expected valid AimResult for distinct team", aim)
        aim!!
        assertEquals(1, aim.activeSlot)
        assertTrue(
            "Expected active near (90,220), got (${aim.activeXNorm * w}, ${aim.activeYNorm * h})",
            hypot((aim.activeXNorm * w - 90f).toDouble(), (aim.activeYNorm * h - 220f).toDouble()) < 6.0
        )
        assertTrue(
            "Expected nearest teammate near (160,220), got (${aim.targetXNorm * w}, ${aim.targetYNorm * h})",
            hypot((aim.targetXNorm * w - 160f).toDouble(), (aim.targetYNorm * h - 220f).toDouble()) < 6.0
        )
        assertTrue("Expected shotAngle ~0°, diff=${angleDiffDeg(aim.shotAngleRad, 0f)}", angleDiffDeg(aim.shotAngleRad, 0f) < 6.0)
        assertTrue("Expected pullAngle ~180°, diff=${angleDiffDeg(aim.pullAngleRad, PI.toFloat())}", angleDiffDeg(aim.pullAngleRad, PI.toFloat()) < 6.0)
    }

    @Test
    fun analyzeFrame_fourIdenticalDuplicates_usesArenaTurnRingAndAvoidsCollapse() {
        val w = 270
        val h = 540
        val pixels = IntArray(w * h)
        fillBg(pixels, w, h, packRgb(40, 50, 62))

        val hpY = 420
        drawHpBar(pixels, w, hpY)
        val r = (0.052f * w).toInt()
        val cardCy = (hpY + 0.135f * w).toInt()

        // All 4 bottom portraits are IDENTICAL (style = 0), slot 0 card highlighted
        for (slot in 0..3) {
            val cx = (((slot + 0.5f) * w) / 4f).roundToInt()
            drawCardBorder(pixels, w, h, cx, cardCy, r, active = (slot == 0))
            drawSpritePattern(pixels, w, h, cx, cardCy, r, style = 0)
        }

        // 4 identical characters on arena; the one at (135, 290) has the bright turn ring!
        // Nearest teammate is straight UP at (135, 210) -> shotAngle ≈ -90°, pullAngle ≈ +90°
        val positions = arrayOf(
            135 to 290, // ACTIVE (turn ring glow)
            135 to 210, // NEAREST teammate (straight up, dist = 80)
            60 to 340,  // far
            215 to 140  // far
        )
        for ((idx, pos) in positions.withIndex()) {
            if (idx == 0) drawArenaTurnRing(pixels, w, h, pos.first, pos.second, r)
            drawSpritePattern(pixels, w, h, pos.first, pos.second, r, style = 0)
        }

        val aim = MonsterStrikeVision.analyzeFrame(pixels, w, h)
        assertNotNull("Expected valid AimResult for 4x duplicate team", aim)
        aim!!
        assertTrue(
            "Expected glowing active ally near (135,290), got (${aim.activeXNorm * w}, ${aim.activeYNorm * h})",
            hypot((aim.activeXNorm * w - 135f).toDouble(), (aim.activeYNorm * h - 290f).toDouble()) < 6.0
        )
        assertTrue(
            "Expected nearest teammate near (135,210), got (${aim.targetXNorm * w}, ${aim.targetYNorm * h})",
            hypot((aim.targetXNorm * w - 135f).toDouble(), (aim.targetYNorm * h - 210f).toDouble()) < 6.0
        )
        assertTrue(
            "Expected shotAngle ~-90°, diff=${angleDiffDeg(aim.shotAngleRad, (-PI / 2.0).toFloat())}",
            angleDiffDeg(aim.shotAngleRad, (-PI / 2.0).toFloat()) < 6.0
        )
        assertTrue(
            "Expected pullAngle ~+90°, diff=${angleDiffDeg(aim.pullAngleRad, (PI / 2.0).toFloat())}",
            angleDiffDeg(aim.pullAngleRad, (PI / 2.0).toFloat()) < 6.0
        )
    }

    @Test
    fun analyzeFrame_blankDarkScreen_returnsNull() {
        val w = 270
        val h = 540
        val pixels = IntArray(w * h)
        fillBg(pixels, w, h, packRgb(5, 5, 5))
        assertNull(MonsterStrikeVision.analyzeFrame(pixels, w, h))
    }
}
