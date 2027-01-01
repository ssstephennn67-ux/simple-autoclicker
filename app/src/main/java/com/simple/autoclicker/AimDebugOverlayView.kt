package com.simple.autoclicker

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

class AimDebugOverlayView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val windowLoc = IntArray(2)
    private val labelRect = RectF()

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = COLOR_OUTLINE
    }
    private val activeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.2f * density
        color = COLOR_ACTIVE
    }
    private val targetRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.2f * density
        color = COLOR_TARGET
    }
    private val activeDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_ACTIVE
    }
    private val targetDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_TARGET
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
        color = COLOR_TARGET
    }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_PILL_BG
    }
    private val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        isFakeBoldText = true
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            11f,
            context.resources.displayMetrics
        )
    }

    private var currentAim: AimResult? = null
    private var fullScreenW: Int = 0
    private var fullScreenH: Int = 0
    private var alphaFactor: Float = 0f
    private var fadeAnimator: ValueAnimator? = null

    fun showAim(
        aim: AimResult,
        screenW: Int,
        screenH: Int,
        onFinished: () -> Unit
    ) {
        fadeAnimator?.cancel()
        currentAim = aim
        fullScreenW = screenW
        fullScreenH = screenH
        alphaFactor = 1f
        invalidate()

        var wasCancelled = false
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SHOW_DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                alphaFactor = if (t <= 0.72f) {
                    1f
                } else {
                    ((1f - t) / 0.28f).coerceIn(0f, 1f)
                }
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    wasCancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!wasCancelled) {
                        fadeAnimator = null
                        currentAim = null
                        alphaFactor = 0f
                        invalidate()
                        onFinished()
                    }
                }
            })
        }
        fadeAnimator = animator
        animator.start()
    }

    fun clearAndCancel() {
        fadeAnimator?.cancel()
        fadeAnimator = null
        currentAim = null
        alphaFactor = 0f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        clearAndCancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val aim = currentAim ?: return
        if (alphaFactor <= 0.01f || fullScreenW <= 0 || fullScreenH <= 0) return

        getLocationOnScreen(windowLoc)
        val ax = aim.activeXNorm * fullScreenW - windowLoc[0]
        val ay = aim.activeYNorm * fullScreenH - windowLoc[1]
        val tx = aim.targetXNorm * fullScreenW - windowLoc[0]
        val ty = aim.targetYNorm * fullScreenH - windowLoc[1]

        val ringRadius = (fullScreenW * 0.058f).coerceIn(18f * density, 44f * density)
        val centerDotRadius = 4f * density

        val baseOutlineAlpha = (0xCC * alphaFactor).roundToInt().coerceIn(0, 255)
        val baseFullAlpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
        val basePillAlpha = (0xD9 * alphaFactor).roundToInt().coerceIn(0, 255)

        outlinePaint.alpha = baseOutlineAlpha
        activeRingPaint.alpha = baseFullAlpha
        targetRingPaint.alpha = baseFullAlpha
        activeDotPaint.alpha = baseFullAlpha
        targetDotPaint.alpha = baseFullAlpha
        arrowPaint.alpha = baseFullAlpha
        pillBgPaint.alpha = basePillAlpha
        pillTextPaint.alpha = baseFullAlpha

        // Connecting aim arrow from active monster to nearest teammate
        val dx = tx - ax
        val dy = ty - ay
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist > ringRadius * 2f) {
            val trim = ringRadius * 0.85f
            val ux = dx / dist
            val uy = dy / dist
            val startX = ax + ux * trim
            val startY = ay + uy * trim
            val endX = tx - ux * trim
            val endY = ty - uy * trim
            val angle = atan2(dy.toDouble(), dx.toDouble()).toFloat()
            val arrowLen = 12f * density
            val wing1X = endX + cos((angle + 2.6f).toDouble()).toFloat() * arrowLen
            val wing1Y = endY + sin((angle + 2.6f).toDouble()).toFloat() * arrowLen
            val wing2X = endX + cos((angle - 2.6f).toDouble()).toFloat() * arrowLen
            val wing2Y = endY + sin((angle - 2.6f).toDouble()).toFloat() * arrowLen

            outlinePaint.strokeWidth = 5.5f * density
            canvas.drawLine(startX, startY, endX, endY, outlinePaint)
            canvas.drawLine(endX, endY, wing1X, wing1Y, outlinePaint)
            canvas.drawLine(endX, endY, wing2X, wing2Y, outlinePaint)

            canvas.drawLine(startX, startY, endX, endY, arrowPaint)
            canvas.drawLine(endX, endY, wing1X, wing1Y, arrowPaint)
            canvas.drawLine(endX, endY, wing2X, wing2Y, arrowPaint)
        }

        // Active monster ring (blue)
        outlinePaint.strokeWidth = 6f * density
        canvas.drawCircle(ax, ay, ringRadius, outlinePaint)
        canvas.drawCircle(ax, ay, ringRadius, activeRingPaint)
        canvas.drawCircle(ax, ay, centerDotRadius, activeDotPaint)

        // Nearest teammate ring (green)
        canvas.drawCircle(tx, ty, ringRadius, outlinePaint)
        canvas.drawCircle(tx, ty, ringRadius, targetRingPaint)
        canvas.drawCircle(tx, ty, centerDotRadius, targetDotPaint)

        // Rounded pill labels
        val activeLabel = "自己 P${aim.activeSlot + 1}"
        val confPercent = (aim.confidence * 100f).roundToInt().coerceIn(0, 100)
        val targetLabel = "隊友 $confPercent%"

        drawPillLabel(canvas, activeLabel, ax, ay, ringRadius, COLOR_ACTIVE, baseFullAlpha)
        drawPillLabel(canvas, targetLabel, tx, ty, ringRadius, COLOR_TARGET, baseFullAlpha)
    }

    private fun drawPillLabel(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        ringRadius: Float,
        textColor: Int,
        fullAlpha: Int
    ) {
        val padH = 7f * density
        val padV = 3f * density
        val textW = pillTextPaint.measureText(text)
        val fm = pillTextPaint.fontMetrics
        val textH = fm.descent - fm.ascent
        val pillW = textW + padH * 2f
        val pillH = textH + padV * 2f
        val edgePad = 6f * density

        val maxLeft = (width - edgePad - pillW).coerceAtLeast(edgePad)
        val left = (cx - pillW / 2f).coerceIn(edgePad, maxLeft)
        val placeBelow = cy < ringRadius + 28f * density
        val rawTop = if (placeBelow) {
            cy + ringRadius + 5f * density
        } else {
            cy - ringRadius - 5f * density - pillH
        }
        val maxTop = (height - edgePad - pillH).coerceAtLeast(edgePad)
        val top = rawTop.coerceIn(edgePad, maxTop)

        labelRect.set(left, top, left + pillW, top + pillH)
        val corner = pillH / 2f
        canvas.drawRoundRect(labelRect, corner, corner, pillBgPaint)

        pillTextPaint.color = textColor
        pillTextPaint.alpha = fullAlpha
        val baseline = top + padV - fm.ascent
        canvas.drawText(text, left + padH, baseline, pillTextPaint)
    }

    companion object {
        private const val SHOW_DURATION_MS = 850L
        private val COLOR_OUTLINE = Color.parseColor("#CC000000")
        private val COLOR_ACTIVE = Color.parseColor("#00B0FF")
        private val COLOR_TARGET = Color.parseColor("#00E676")
        private val COLOR_PILL_BG = Color.parseColor("#D9101820")
    }
}
