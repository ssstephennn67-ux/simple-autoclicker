package com.simple.autoclicker

import android.content.Context
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class ActionType {
    TAP,
    MONSTER_STRIKE_SWIPE
}

data class ClickerConfig(
    val actionType: ActionType = ActionType.TAP,
    val intervalMs: Long = 1000L,
    val swipeDurationMs: Long = 260L,
    val swipeDistancePercent: Int = 30
)

object ClickerSettings {
    const val PREFS_NAME = "simple_autoclicker_prefs"
    private const val KEY_ACTION_TYPE = "action_type"
    private const val KEY_INTERVAL_MS = "interval_ms"
    private const val KEY_SWIPE_DURATION_MS = "swipe_duration_ms"
    private const val KEY_SWIPE_DISTANCE_PERCENT = "swipe_distance_percent"

    const val MIN_INTERVAL_MS = 100L
    const val MAX_INTERVAL_MS = 10000L
    const val INTERVAL_STEP_MS = 100L

    const val MIN_SWIPE_DURATION_MS = 120L
    const val MAX_SWIPE_DURATION_MS = 600L
    const val SWIPE_DURATION_STEP_MS = 20L

    const val MIN_SWIPE_DISTANCE_PERCENT = 15
    const val MAX_SWIPE_DISTANCE_PERCENT = 50
    const val SWIPE_DISTANCE_STEP_PERCENT = 5

    const val SWIPE_COOLDOWN_PADDING_MS = 150L

    fun load(context: Context): ClickerConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawType = prefs.getString(KEY_ACTION_TYPE, ActionType.TAP.name)
        val actionType = ActionType.entries.firstOrNull { it.name == rawType } ?: ActionType.TAP
        val rawInterval = prefs.getLong(KEY_INTERVAL_MS, 1000L)
        val rawDuration = prefs.getLong(KEY_SWIPE_DURATION_MS, 260L)
        val rawDistance = prefs.getInt(KEY_SWIPE_DISTANCE_PERCENT, 30)
        return normalizeConfig(
            ClickerConfig(
                actionType = actionType,
                intervalMs = rawInterval,
                swipeDurationMs = rawDuration,
                swipeDistancePercent = rawDistance
            )
        )
    }

    fun save(context: Context, config: ClickerConfig) {
        val normalized = normalizeConfig(config)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTION_TYPE, normalized.actionType.name)
            .putLong(KEY_INTERVAL_MS, normalized.intervalMs)
            .putLong(KEY_SWIPE_DURATION_MS, normalized.swipeDurationMs)
            .putInt(KEY_SWIPE_DISTANCE_PERCENT, normalized.swipeDistancePercent)
            .apply()
    }

    fun normalizeConfig(config: ClickerConfig): ClickerConfig {
        val snappedInterval = snapLong(
            value = config.intervalMs,
            minVal = MIN_INTERVAL_MS,
            maxVal = MAX_INTERVAL_MS,
            step = INTERVAL_STEP_MS
        )
        val snappedDuration = snapLong(
            value = config.swipeDurationMs,
            minVal = MIN_SWIPE_DURATION_MS,
            maxVal = MAX_SWIPE_DURATION_MS,
            step = SWIPE_DURATION_STEP_MS
        )
        val snappedDistance = snapInt(
            value = config.swipeDistancePercent,
            minVal = MIN_SWIPE_DISTANCE_PERCENT,
            maxVal = MAX_SWIPE_DISTANCE_PERCENT,
            step = SWIPE_DISTANCE_STEP_PERCENT
        )
        return ClickerConfig(
            actionType = config.actionType,
            intervalMs = snappedInterval,
            swipeDurationMs = snappedDuration,
            swipeDistancePercent = snappedDistance
        )
    }

    fun formatIntervalLabel(intervalMs: Long): String {
        val safe = intervalMs.coerceAtLeast(MIN_INTERVAL_MS)
        return when {
            safe < 1000L -> "${safe}ms"
            safe % 1000L == 0L -> "${safe / 1000L}s"
            else -> String.format(Locale.US, "%.1fs", safe / 1000.0)
        }
    }

    fun effectiveLoopDelayMs(config: ClickerConfig): Long {
        val normalized = normalizeConfig(config)
        return when (normalized.actionType) {
            ActionType.TAP -> normalized.intervalMs.coerceAtLeast(MIN_INTERVAL_MS)
            ActionType.MONSTER_STRIKE_SWIPE -> max(
                normalized.intervalMs,
                normalized.swipeDurationMs + SWIPE_COOLDOWN_PADDING_MS
            )
        }
    }

    fun effectiveTapDurationMs(intervalMs: Long): Long {
        val half = max(20L, intervalMs / 2L)
        return min(50L, half)
    }

    private fun snapLong(value: Long, minVal: Long, maxVal: Long, step: Long): Long {
        val clamped = value.coerceIn(minVal, maxVal)
        val steps = ((clamped - minVal).toDouble() / step.toDouble()).roundToLong()
        return (minVal + steps * step).coerceIn(minVal, maxVal)
    }

    private fun snapInt(value: Int, minVal: Int, maxVal: Int, step: Int): Int {
        val clamped = value.coerceIn(minVal, maxVal)
        val steps = ((clamped - minVal).toFloat() / step.toFloat()).roundToInt()
        return (minVal + steps * step).coerceIn(minVal, maxVal)
    }
}
