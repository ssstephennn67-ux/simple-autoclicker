package com.simple.autoclicker

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class ClickerMode {
    IDLE,
    POSITIONING,
    RUNNING
}

data class PointI(val x: Int, val y: Int)

data class PointFCompat(val x: Float, val y: Float)

data class SwipeSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val angleRad: Float
)

object ClickerGeometry {

    fun clampTopLeft(
        x: Int,
        y: Int,
        viewW: Int,
        viewH: Int,
        screenW: Int,
        screenH: Int
    ): PointI {
        val maxX = max(0, screenW - max(0, viewW))
        val maxY = max(0, screenH - max(0, viewH))
        return PointI(
            x = x.coerceIn(0, maxX),
            y = y.coerceIn(0, maxY)
        )
    }

    fun clampTapPoint(
        x: Float,
        y: Float,
        screenW: Int,
        screenH: Int
    ): PointFCompat {
        val safeMaxX = if (screenW > 3) (screenW - 2).toFloat() else max(1f, screenW.toFloat() - 1f)
        val safeMaxY = if (screenH > 3) (screenH - 2).toFloat() else max(1f, screenH.toFloat() - 1f)
        return PointFCompat(
            x = x.coerceIn(1f, max(1f, safeMaxX)),
            y = y.coerceIn(1f, max(1f, safeMaxY))
        )
    }

    fun overlaps(
        fabX: Int,
        fabY: Int,
        fabW: Int,
        fabH: Int,
        tapX: Float,
        tapY: Float,
        marginPx: Int
    ): Boolean {
        val left = (fabX - marginPx).toFloat()
        val top = (fabY - marginPx).toFloat()
        val right = (fabX + fabW + marginPx).toFloat()
        val bottom = (fabY + fabH + marginPx).toFloat()
        return tapX in left..right && tapY in top..bottom
    }

    fun avoidOverlapForFab(
        fabX: Int,
        fabY: Int,
        fabW: Int,
        fabH: Int,
        tapX: Float,
        tapY: Float,
        screenW: Int,
        screenH: Int,
        marginPx: Int
    ): PointI {
        val clampedCurrent = clampTopLeft(fabX, fabY, fabW, fabH, screenW, screenH)
        val safeMargin = max(0, marginPx)
        if (!overlaps(clampedCurrent.x, clampedCurrent.y, fabW, fabH, tapX, tapY, safeMargin)) {
            return clampedCurrent
        }

        val leftX = safeMargin
        val rightX = screenW - fabW - safeMargin
        val topY = safeMargin * 2
        val bottomY = screenH - fabH - safeMargin * 2

        val preferredX = if (tapX < screenW / 2f) rightX else leftX
        val alternateX = if (preferredX == rightX) leftX else rightX
        val preferredY = if (tapY < screenH / 2f) bottomY else topY
        val alternateY = if (preferredY == bottomY) topY else bottomY

        val candidates = listOf(
            clampTopLeft(preferredX, clampedCurrent.y, fabW, fabH, screenW, screenH),
            clampTopLeft(clampedCurrent.x, preferredY, fabW, fabH, screenW, screenH),
            clampTopLeft(preferredX, preferredY, fabW, fabH, screenW, screenH),
            clampTopLeft(alternateX, preferredY, fabW, fabH, screenW, screenH),
            clampTopLeft(preferredX, alternateY, fabW, fabH, screenW, screenH),
            clampTopLeft(alternateX, alternateY, fabW, fabH, screenW, screenH)
        )

        return candidates.firstOrNull { candidate ->
            !overlaps(candidate.x, candidate.y, fabW, fabH, tapX, tapY, safeMargin)
        } ?: candidates.first()
    }

    fun generateRandomSwipe(
        anchorX: Float,
        anchorY: Float,
        screenW: Int,
        screenH: Int,
        distancePercent: Int,
        edgeMarginPx: Float,
        verticalMarginPx: Float,
        startJitterPx: Float,
        random: Random = Random.Default
    ): SwipeSegment {
        val safeW = max(1, screenW).toFloat()
        val safeH = max(1, screenH).toFloat()
        val minX = edgeMarginPx.coerceIn(0f, safeW * 0.2f)
        val maxX = max(minX + 1f, safeW - minX).coerceAtMost(max(1f, safeW - 1f))
        val minY = verticalMarginPx.coerceIn(0f, safeH * 0.2f)
        val maxY = max(minY + 1f, safeH - minY).coerceAtMost(max(1f, safeH - 1f))

        val jitter = max(0f, startJitterPx)
        val sx = (anchorX + (random.nextFloat() * 2f - 1f) * jitter).coerceIn(minX, maxX)
        val sy = (anchorY + (random.nextFloat() * 2f - 1f) * jitter).coerceIn(minY, maxY)

        val baseLen = min(safeW, safeH) * (distancePercent.coerceIn(15, 50) / 100f)

        var bestEndX = sx
        var bestEndY = sy
        var bestDist = -1f

        repeat(12) {
            val angle = random.nextDouble(0.0, 2.0 * PI)
            val lengthFactor = 0.75f + random.nextFloat() * 0.30f
            val targetLen = baseLen * lengthFactor
            val rawEndX = sx + (cos(angle) * targetLen).toFloat()
            val rawEndY = sy + (sin(angle) * targetLen).toFloat()
            val endX = rawEndX.coerceIn(minX, maxX)
            val endY = rawEndY.coerceIn(minY, maxY)
            val actualDist = hypot((endX - sx).toDouble(), (endY - sy).toDouble()).toFloat()
            if (actualDist > bestDist) {
                bestDist = actualDist
                bestEndX = endX
                bestEndY = endY
            }
            if (actualDist >= baseLen * 0.65f) {
                return SwipeSegment(
                    startX = sx,
                    startY = sy,
                    endX = endX,
                    endY = endY,
                    angleRad = atan2(endY - sy, endX - sx)
                )
            }
        }

        return SwipeSegment(
            startX = sx,
            startY = sy,
            endX = bestEndX,
            endY = bestEndY,
            angleRad = atan2(bestEndY - sy, bestEndX - sx)
        )
    }
}
