package com.simple.autoclicker

import android.content.Context
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

enum class ActionType {
    TAP,
    MONSTER_STRIKE_SWIPE
}

enum class AimStatus {
    NONE,
    AIM_HIT,
    AIM_NO_MATCH,
    PERMISSION_DENIED,
    RATE_LIMITED,
    SCREENSHOT_ERROR
}

data class ClickerConfig(
    val actionType: ActionType = ActionType.TAP,
    val intervalMinMs: Long = 1000L,
    val intervalMaxMs: Long = 2000L,
    val swipeDurationMs: Long = 260L,
    val swipeDistancePercent: Int = 30,
    val perfectGaugeEnabled: Boolean = true,
    val perfectReleaseMs: Long = 700L,
    val autoAimTeammateEnabled: Boolean = true,
    val aimDebugOverlayEnabled: Boolean = true
)

object ClickerSettings {
    const val PREFS_NAME = "simple_autoclicker_prefs"
    private const val KEY_ACTION_TYPE = "action_type"
    private const val KEY_LEGACY_INTERVAL_MS = "interval_ms"
    private const val KEY_INTERVAL_MIN_MS = "interval_min_ms"
    private const val KEY_INTERVAL_MAX_MS = "interval_max_ms"
    private const val KEY_SWIPE_DURATION_MS = "swipe_duration_ms"
    private const val KEY_SWIPE_DISTANCE_PERCENT = "swipe_distance_percent"
    private const val KEY_PERFECT_GAUGE_ENABLED = "perfect_gauge_enabled"
    private const val KEY_PERFECT_RELEASE_MS = "perfect_release_ms"
    private const val KEY_AUTO_AIM_TEAMMATE_ENABLED = "auto_aim_teammate_enabled"
    private const val KEY_AIM_DEBUG_OVERLAY_ENABLED = "aim_debug_overlay_enabled"

    const val MIN_INTERVAL_MS = 100L
    const val MAX_INTERVAL_MS = 10000L
    const val INTERVAL_STEP_MS = 100L

    const val MIN_SWIPE_DURATION_MS = 120L
    const val MAX_SWIPE_DURATION_MS = 600L
    const val SWIPE_DURATION_STEP_MS = 20L

    const val MIN_SWIPE_DISTANCE_PERCENT = 15
    const val MAX_SWIPE_DISTANCE_PERCENT = 50
    const val SWIPE_DISTANCE_STEP_PERCENT = 5

    const val PULL_STROKE_DURATION_MS = 60L
    const val MIN_PERFECT_RELEASE_MS = 300L
    const val MAX_PERFECT_RELEASE_MS = 1500L
    const val PERFECT_RELEASE_STEP_MS = 10L

    const val SWIPE_COOLDOWN_PADDING_MS = 200L
    const val MIN_SCREENSHOT_INTERVAL_MS = 1200L

    fun load(context: Context): ClickerConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawType = prefs.getString(KEY_ACTION_TYPE, ActionType.TAP.name)
        val actionType = ActionType.entries.firstOrNull { it.name == rawType } ?: ActionType.TAP
        val hasRangeKeys = prefs.contains(KEY_INTERVAL_MIN_MS) || prefs.contains(KEY_INTERVAL_MAX_MS)
        val rawIntervalMin: Long
        val rawIntervalMax: Long
        if (hasRangeKeys) {
            rawIntervalMin = prefs.getLong(KEY_INTERVAL_MIN_MS, 1000L)
            rawIntervalMax = prefs.getLong(KEY_INTERVAL_MAX_MS, 2000L)
        } else if (prefs.contains(KEY_LEGACY_INTERVAL_MS)) {
            val legacy = prefs.getLong(KEY_LEGACY_INTERVAL_MS, 1000L)
            rawIntervalMin = legacy
            rawIntervalMax = (legacy + 1000L).coerceAtMost(MAX_INTERVAL_MS)
        } else {
            rawIntervalMin = 1000L
            rawIntervalMax = 2000L
        }
        val rawDuration = prefs.getLong(KEY_SWIPE_DURATION_MS, 260L)
        val rawDistance = prefs.getInt(KEY_SWIPE_DISTANCE_PERCENT, 30)
        val perfectEnabled = prefs.getBoolean(KEY_PERFECT_GAUGE_ENABLED, true)
        val rawPerfectRelease = prefs.getLong(KEY_PERFECT_RELEASE_MS, 700L)
        val autoAimEnabled = prefs.getBoolean(KEY_AUTO_AIM_TEAMMATE_ENABLED, true)
        val aimDebugEnabled = prefs.getBoolean(KEY_AIM_DEBUG_OVERLAY_ENABLED, true)
        return normalizeConfig(
            ClickerConfig(
                actionType = actionType,
                intervalMinMs = rawIntervalMin,
                intervalMaxMs = rawIntervalMax,
                swipeDurationMs = rawDuration,
                swipeDistancePercent = rawDistance,
                perfectGaugeEnabled = perfectEnabled,
                perfectReleaseMs = rawPerfectRelease,
                autoAimTeammateEnabled = autoAimEnabled,
                aimDebugOverlayEnabled = aimDebugEnabled
            )
        )
    }

    fun save(context: Context, config: ClickerConfig) {
        val normalized = normalizeConfig(config)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTION_TYPE, normalized.actionType.name)
            .putLong(KEY_INTERVAL_MIN_MS, normalized.intervalMinMs)
            .putLong(KEY_INTERVAL_MAX_MS, normalized.intervalMaxMs)
            .putLong(KEY_LEGACY_INTERVAL_MS, normalized.intervalMinMs)
            .putLong(KEY_SWIPE_DURATION_MS, normalized.swipeDurationMs)
            .putInt(KEY_SWIPE_DISTANCE_PERCENT, normalized.swipeDistancePercent)
            .putBoolean(KEY_PERFECT_GAUGE_ENABLED, normalized.perfectGaugeEnabled)
            .putLong(KEY_PERFECT_RELEASE_MS, normalized.perfectReleaseMs)
            .putBoolean(KEY_AUTO_AIM_TEAMMATE_ENABLED, normalized.autoAimTeammateEnabled)
            .putBoolean(KEY_AIM_DEBUG_OVERLAY_ENABLED, normalized.aimDebugOverlayEnabled)
            .apply()
    }

    fun normalizeConfig(config: ClickerConfig): ClickerConfig {
        val snappedMin = snapLong(
            value = config.intervalMinMs,
            minVal = MIN_INTERVAL_MS,
            maxVal = MAX_INTERVAL_MS,
            step = INTERVAL_STEP_MS
        )
        val snappedMax = snapLong(
            value = config.intervalMaxMs,
            minVal = MIN_INTERVAL_MS,
            maxVal = MAX_INTERVAL_MS,
            step = INTERVAL_STEP_MS
        )
        val loInterval = min(snappedMin, snappedMax)
        val hiInterval = max(snappedMin, snappedMax)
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
        val snappedPerfectRelease = snapLong(
            value = config.perfectReleaseMs,
            minVal = MIN_PERFECT_RELEASE_MS,
            maxVal = MAX_PERFECT_RELEASE_MS,
            step = PERFECT_RELEASE_STEP_MS
        )
        return ClickerConfig(
            actionType = config.actionType,
            intervalMinMs = loInterval,
            intervalMaxMs = hiInterval,
            swipeDurationMs = snappedDuration,
            swipeDistancePercent = snappedDistance,
            perfectGaugeEnabled = config.perfectGaugeEnabled,
            perfectReleaseMs = snappedPerfectRelease,
            autoAimTeammateEnabled = config.autoAimTeammateEnabled,
            aimDebugOverlayEnabled = config.aimDebugOverlayEnabled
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

    fun formatIntervalRangeLabel(minMs: Long, maxMs: Long): String {
        val lo = min(minMs, maxMs).coerceAtLeast(MIN_INTERVAL_MS)
        val hi = max(minMs, maxMs).coerceAtLeast(lo)
        return if (lo == hi) {
            formatIntervalLabel(lo)
        } else {
            "${formatIntervalLabel(lo)}–${formatIntervalLabel(hi)}"
        }
    }

    fun formatRunningOverlayLabel(
        config: ClickerConfig,
        count: Int,
        aimStatus: AimStatus = AimStatus.NONE,
        autoAimSupported: Boolean = true
    ): String {
        val interval = formatIntervalRangeLabel(config.intervalMinMs, config.intervalMaxMs)
        if (config.actionType == ActionType.TAP) {
            return "$interval · $count"
        }
        val autoAimActive = autoAimSupported && config.autoAimTeammateEnabled
        if (autoAimActive) {
            return when (aimStatus) {
                AimStatus.NONE -> if (config.perfectGaugeEnabled) {
                    "瞄準 ${config.perfectReleaseMs}ms · $count"
                } else {
                    "瞄準 $interval · $count"
                }
                AimStatus.AIM_HIT -> if (config.perfectGaugeEnabled) {
                    "✓瞄準 ${config.perfectReleaseMs}ms · $count"
                } else {
                    "✓瞄準 $interval · $count"
                }
                AimStatus.AIM_NO_MATCH -> "未識別(亂拉) · $count"
                AimStatus.PERMISSION_DENIED -> "無截圖權限 · $count"
                AimStatus.RATE_LIMITED -> "截圖冷卻中 · $count"
                AimStatus.SCREENSHOT_ERROR -> "截圖失敗 · $count"
            }
        }
        return if (config.perfectGaugeEnabled) {
            "P ${config.perfectReleaseMs}ms · $count"
        } else {
            "亂拉 $interval · $count"
        }
    }

    fun computeRemainingHoldMs(targetTotalMs: Long, elapsedSincePullStartMs: Long): Long {
        return (targetTotalMs - elapsedSincePullStartMs).coerceAtLeast(10L)
    }

    fun effectiveLoopBoundsMs(config: ClickerConfig): Pair<Long, Long> {
        val normalized = normalizeConfig(config)
        val floor = when (normalized.actionType) {
            ActionType.TAP -> MIN_INTERVAL_MS
            ActionType.MONSTER_STRIKE_SWIPE -> {
                val activeGestureMs = if (normalized.perfectGaugeEnabled) {
                    normalized.perfectReleaseMs
                } else {
                    normalized.swipeDurationMs
                }
                val baseMin = activeGestureMs + SWIPE_COOLDOWN_PADDING_MS
                val screenshotMin = if (normalized.autoAimTeammateEnabled) {
                    MIN_SCREENSHOT_INTERVAL_MS
                } else {
                    0L
                }
                max(baseMin, screenshotMin)
            }
        }
        val effectiveMin = max(normalized.intervalMinMs, floor)
        val effectiveMax = max(normalized.intervalMaxMs, effectiveMin)
        return Pair(effectiveMin, effectiveMax)
    }

    fun nextLoopDelayMs(config: ClickerConfig, random: Random = Random.Default): Long {
        val (minMs, maxMs) = effectiveLoopBoundsMs(config)
        return if (maxMs <= minMs) {
            minMs
        } else {
            random.nextLong(minMs, maxMs + 1L)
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
