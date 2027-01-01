package com.simple.autoclicker

import kotlin.math.max

enum class ClickerMode {
    IDLE,
    POSITIONING,
    RUNNING
}

data class PointI(val x: Int, val y: Int)

data class PointFCompat(val x: Float, val y: Float)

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
}
