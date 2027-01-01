package com.simple.autoclicker

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator

import kotlin.math.cos
import kotlin.math.sin

class TargetBoxView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val borderWidthPx = 3f * density
    private val cornerRadiusPx = 12f * density
    private val crosshairHalfLenPx = 14f * density
    private val crosshairStrokePx = 2f * density
    private val dotRadiusPx = 4.5f * density
    private val arrowHeadLenPx = 9f * density
    private val rect = RectF()

    private var actionType = ActionType.TAP
    private var isLocked = false
    private var pulseProgress = 0f
    private var swipePulseAngleRad: Float? = null
    private var pulseAnimator: ValueAnimator? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = borderWidthPx
    }
    private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = crosshairStrokePx
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
    }

    init {
        applyColors()
    }

    fun setActionType(type: ActionType) {
        if (actionType == type) return
        actionType = type
        applyColors()
        invalidate()
    }

    fun setLocked(locked: Boolean) {
        if (isLocked == locked) return
        isLocked = locked
        applyColors()
        invalidate()
    }

    fun pulseTapFeedback() {
        swipePulseAngleRad = null
        startPulseAnimator(280L)
    }

    fun pulseSwipeFeedback(angleRad: Float) {
        swipePulseAngleRad = angleRad
        startPulseAnimator(360L)
    }

    private fun startPulseAnimator(durationMs: Long) {
        pulseAnimator?.cancel()
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                pulseProgress = animator.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    override fun onDetachedFromWindow() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        super.onDetachedFromWindow()
    }

    private fun applyColors() {
        val (fillColor, strokeColor) = when (actionType) {
            ActionType.TAP -> if (isLocked) {
                COLOR_TAP_LOCKED_FILL to COLOR_TAP_LOCKED_STROKE
            } else {
                COLOR_TAP_EDIT_FILL to COLOR_TAP_EDIT_STROKE
            }

            ActionType.MONSTER_STRIKE_SWIPE -> if (isLocked) {
                COLOR_SWIPE_LOCKED_FILL to COLOR_SWIPE_LOCKED_STROKE
            } else {
                COLOR_SWIPE_EDIT_FILL to COLOR_SWIPE_EDIT_STROKE
            }
        }
        fillPaint.color = fillColor
        borderPaint.color = strokeColor
        crosshairPaint.color = strokeColor
        dotPaint.color = strokeColor
        pulsePaint.color = strokeColor
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val inset = borderWidthPx / 2f + 1f
        rect.set(inset, inset, width - inset, height - inset)

        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, fillPaint)
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, borderPaint)

        val cx = width / 2f
        val cy = height / 2f

        canvas.drawLine(cx - crosshairHalfLenPx, cy, cx + crosshairHalfLenPx, cy, crosshairPaint)
        canvas.drawLine(cx, cy - crosshairHalfLenPx, cx, cy + crosshairHalfLenPx, crosshairPaint)

        if (pulseProgress > 0f && pulseProgress < 1f) {
            val alpha = ((1f - pulseProgress) * 235f).toInt().coerceIn(0, 255)
            pulsePaint.alpha = alpha
            val angle = swipePulseAngleRad
            if (angle != null) {
                val maxLen = minOf(width, height) * 0.44f
                val len = dotRadiusPx + (maxLen - dotRadiusPx) * pulseProgress
                val cosA = cos(angle.toDouble()).toFloat()
                val sinA = sin(angle.toDouble()).toFloat()
                val tipX = cx + cosA * len
                val tipY = cy + sinA * len
                canvas.drawLine(cx, cy, tipX, tipY, pulsePaint)
                val headAngle1 = angle + 2.55f
                val headAngle2 = angle - 2.55f
                canvas.drawLine(
                    tipX,
                    tipY,
                    tipX + cos(headAngle1.toDouble()).toFloat() * arrowHeadLenPx,
                    tipY + sin(headAngle1.toDouble()).toFloat() * arrowHeadLenPx,
                    pulsePaint
                )
                canvas.drawLine(
                    tipX,
                    tipY,
                    tipX + cos(headAngle2.toDouble()).toFloat() * arrowHeadLenPx,
                    tipY + sin(headAngle2.toDouble()).toFloat() * arrowHeadLenPx,
                    pulsePaint
                )
            } else {
                val maxPulseRadius = minOf(width, height) * 0.42f
                val radius = dotRadiusPx + (maxPulseRadius - dotRadiusPx) * pulseProgress
                canvas.drawCircle(cx, cy, radius, pulsePaint)
            }
        }

        val dotScale = if (pulseProgress > 0f && pulseProgress < 1f) {
            1f + 0.55f * (1f - pulseProgress)
        } else {
            1f
        }
        canvas.drawCircle(cx, cy, dotRadiusPx * dotScale, dotPaint)
    }

    companion object {
        private val COLOR_TAP_EDIT_FILL = Color.parseColor("#331E88E5")
        private val COLOR_TAP_EDIT_STROKE = Color.parseColor("#1E88E5")
        private val COLOR_TAP_LOCKED_FILL = Color.parseColor("#222E7D32")
        private val COLOR_TAP_LOCKED_STROKE = Color.parseColor("#2E7D32")

        private val COLOR_SWIPE_EDIT_FILL = Color.parseColor("#33FB8C00")
        private val COLOR_SWIPE_EDIT_STROKE = Color.parseColor("#FB8C00")
        private val COLOR_SWIPE_LOCKED_FILL = Color.parseColor("#2200897B")
        private val COLOR_SWIPE_LOCKED_STROKE = Color.parseColor("#00897B")
    }
}
