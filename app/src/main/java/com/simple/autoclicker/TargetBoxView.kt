package com.simple.autoclicker

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator

class TargetBoxView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val borderWidthPx = 3f * density
    private val cornerRadiusPx = 12f * density
    private val crosshairHalfLenPx = 14f * density
    private val crosshairStrokePx = 2f * density
    private val dotRadiusPx = 4.5f * density
    private val rect = RectF()

    private var isLocked = false
    private var pulseProgress = 0f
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
    }

    init {
        applyColors()
    }

    fun setLocked(locked: Boolean) {
        if (isLocked == locked) return
        isLocked = locked
        applyColors()
        invalidate()
    }

    fun pulseTapFeedback() {
        pulseAnimator?.cancel()
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280L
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
        if (isLocked) {
            fillPaint.color = COLOR_LOCKED_FILL
            borderPaint.color = COLOR_LOCKED_STROKE
            crosshairPaint.color = COLOR_LOCKED_STROKE
            dotPaint.color = COLOR_LOCKED_STROKE
            pulsePaint.color = COLOR_LOCKED_STROKE
        } else {
            fillPaint.color = COLOR_EDIT_FILL
            borderPaint.color = COLOR_EDIT_STROKE
            crosshairPaint.color = COLOR_EDIT_STROKE
            dotPaint.color = COLOR_EDIT_STROKE
            pulsePaint.color = COLOR_EDIT_STROKE
        }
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
            val maxPulseRadius = minOf(width, height) * 0.42f
            val radius = dotRadiusPx + (maxPulseRadius - dotRadiusPx) * pulseProgress
            pulsePaint.alpha = ((1f - pulseProgress) * 230f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, radius, pulsePaint)
        }

        val dotScale = if (pulseProgress > 0f && pulseProgress < 1f) {
            1f + 0.55f * (1f - pulseProgress)
        } else {
            1f
        }
        canvas.drawCircle(cx, cy, dotRadiusPx * dotScale, dotPaint)
    }

    companion object {
        private val COLOR_EDIT_FILL = Color.parseColor("#331E88E5")
        private val COLOR_EDIT_STROKE = Color.parseColor("#1E88E5")
        private val COLOR_LOCKED_FILL = Color.parseColor("#222E7D32")
        private val COLOR_LOCKED_STROKE = Color.parseColor("#2E7D32")
    }
}
