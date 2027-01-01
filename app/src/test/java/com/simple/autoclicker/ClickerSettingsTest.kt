package com.simple.autoclicker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ClickerSettingsTest {

    @Test
    fun normalizeConfig_clampsAndSnapsToSliderSteps() {
        val defaults = ClickerConfig()
        assertEquals(1000L, defaults.intervalMinMs)
        assertEquals(2000L, defaults.intervalMaxMs)

        val low = ClickerSettings.normalizeConfig(
            ClickerConfig(
                actionType = ActionType.TAP,
                intervalMinMs = 15L,
                intervalMaxMs = 249L,
                swipeDurationMs = 50L,
                swipeDistancePercent = 3,
                perfectReleaseMs = 120L
            )
        )
        assertEquals(100L, low.intervalMinMs)
        assertEquals(200L, low.intervalMaxMs)
        assertEquals(120L, low.swipeDurationMs)
        assertEquals(15, low.swipeDistancePercent)
        assertEquals(300L, low.perfectReleaseMs)

        val swapped = ClickerSettings.normalizeConfig(
            ClickerConfig(
                actionType = ActionType.MONSTER_STRIKE_SWIPE,
                intervalMinMs = 2500L,
                intervalMaxMs = 1249L,
                swipeDurationMs = 271L,
                swipeDistancePercent = 32,
                perfectReleaseMs = 716L
            )
        )
        assertEquals(1200L, swapped.intervalMinMs)
        assertEquals(2500L, swapped.intervalMaxMs)
        assertEquals(280L, swapped.swipeDurationMs)
        assertEquals(30, swapped.swipeDistancePercent)
        assertEquals(720L, swapped.perfectReleaseMs)

        val high = ClickerSettings.normalizeConfig(
            ClickerConfig(
                actionType = ActionType.MONSTER_STRIKE_SWIPE,
                intervalMinMs = 99999L,
                intervalMaxMs = 99999L,
                swipeDurationMs = 2000L,
                swipeDistancePercent = 99,
                perfectReleaseMs = 9999L
            )
        )
        assertEquals(10000L, high.intervalMinMs)
        assertEquals(10000L, high.intervalMaxMs)
        assertEquals(600L, high.swipeDurationMs)
        assertEquals(50, high.swipeDistancePercent)
        assertEquals(1500L, high.perfectReleaseMs)
        assertEquals(true, ClickerConfig().aimDebugOverlayEnabled)
        assertEquals(
            false,
            ClickerSettings.normalizeConfig(ClickerConfig(aimDebugOverlayEnabled = false)).aimDebugOverlayEnabled
        )
    }

    @Test
    fun computeRemainingHoldMs_compensatesElapsedAndFloorsAt10ms() {
        assertEquals(630L, ClickerSettings.computeRemainingHoldMs(700L, 70L))
        assertEquals(10L, ClickerSettings.computeRemainingHoldMs(700L, 700L))
        assertEquals(10L, ClickerSettings.computeRemainingHoldMs(700L, 850L))
    }

    @Test
    fun formatIntervalLabel_formatsMsAndSeconds() {
        assertEquals("200ms", ClickerSettings.formatIntervalLabel(200L))
        assertEquals("500ms", ClickerSettings.formatIntervalLabel(500L))
        assertEquals("1s", ClickerSettings.formatIntervalLabel(1000L))
        assertEquals("1.5s", ClickerSettings.formatIntervalLabel(1500L))
        assertEquals("3s", ClickerSettings.formatIntervalLabel(3000L))

        assertEquals("1s–2s", ClickerSettings.formatIntervalRangeLabel(1000L, 2000L))
        assertEquals("500ms–1.5s", ClickerSettings.formatIntervalRangeLabel(500L, 1500L))
        assertEquals("1s", ClickerSettings.formatIntervalRangeLabel(1000L, 1000L))
    }

    @Test
    fun formatRunningOverlayLabel_reflectsAimStatusAndModes() {
        val tapConfig = ClickerConfig(
            actionType = ActionType.TAP,
            intervalMinMs = 1000L,
            intervalMaxMs = 2000L
        )
        assertEquals("1s–2s · 3", ClickerSettings.formatRunningOverlayLabel(tapConfig, 3, AimStatus.AIM_HIT))

        val aimPerfect = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMinMs = 1200L,
            intervalMaxMs = 2000L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = true
        )
        assertEquals("瞄準 700ms · 4", ClickerSettings.formatRunningOverlayLabel(aimPerfect, 4, AimStatus.NONE))
        assertEquals("✓瞄準 700ms · 4", ClickerSettings.formatRunningOverlayLabel(aimPerfect, 4, AimStatus.AIM_HIT))
        assertEquals("未識別(亂拉) · 4", ClickerSettings.formatRunningOverlayLabel(aimPerfect, 4, AimStatus.AIM_NO_MATCH))
        assertEquals("無截圖權限 · 4", ClickerSettings.formatRunningOverlayLabel(aimPerfect, 4, AimStatus.PERMISSION_DENIED))
        assertEquals("截圖冷卻中 · 4", ClickerSettings.formatRunningOverlayLabel(aimPerfect, 4, AimStatus.RATE_LIMITED))
        assertEquals("截圖失敗 · 4", ClickerSettings.formatRunningOverlayLabel(aimPerfect, 4, AimStatus.SCREENSHOT_ERROR))

        val aimNoPerfect = aimPerfect.copy(perfectGaugeEnabled = false, intervalMinMs = 1500L, intervalMaxMs = 2500L)
        assertEquals("✓瞄準 1.5s–2.5s · 2", ClickerSettings.formatRunningOverlayLabel(aimNoPerfect, 2, AimStatus.AIM_HIT))

        assertEquals(
            "P 700ms · 2",
            ClickerSettings.formatRunningOverlayLabel(aimPerfect, 2, AimStatus.AIM_HIT, autoAimSupported = false)
        )
        assertEquals(
            "亂拉 1.5s–2.5s · 2",
            ClickerSettings.formatRunningOverlayLabel(aimNoPerfect, 2, AimStatus.AIM_HIT, autoAimSupported = false)
        )

        val noAimPerfect = aimPerfect.copy(autoAimTeammateEnabled = false)
        val noAimRaw = noAimPerfect.copy(perfectGaugeEnabled = false, intervalMinMs = 1500L, intervalMaxMs = 2500L)
        assertEquals("P 700ms · 2", ClickerSettings.formatRunningOverlayLabel(noAimPerfect, 2, AimStatus.AIM_HIT))
        assertEquals("亂拉 1.5s–2.5s · 2", ClickerSettings.formatRunningOverlayLabel(noAimRaw, 2, AimStatus.AIM_HIT))
    }

    @Test
    fun effectiveLoopBoundsAndNextDelay_respectsFloorAndRandomizes() {
        val fastTap = ClickerConfig(
            actionType = ActionType.TAP,
            intervalMinMs = 200L,
            intervalMaxMs = 500L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L
        )
        assertEquals(Pair(200L, 500L), ClickerSettings.effectiveLoopBoundsMs(fastTap))

        val fastRawSwipe = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMinMs = 200L,
            intervalMaxMs = 1000L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = false,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = false
        )
        assertEquals(Pair(460L, 1000L), ClickerSettings.effectiveLoopBoundsMs(fastRawSwipe))

        val fastPerfectSwipe = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMinMs = 500L,
            intervalMaxMs = 1500L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = false
        )
        assertEquals(Pair(900L, 1500L), ClickerSettings.effectiveLoopBoundsMs(fastPerfectSwipe))

        val autoAimDefault = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMinMs = 1000L,
            intervalMaxMs = 2000L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = true
        )
        assertEquals(Pair(1200L, 2000L), ClickerSettings.effectiveLoopBoundsMs(autoAimDefault))

        val slowSwipe = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMinMs = 1500L,
            intervalMaxMs = 3000L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = true
        )
        assertEquals(Pair(1500L, 3000L), ClickerSettings.effectiveLoopBoundsMs(slowSwipe))

        val rng = Random(42)
        val samples = (1..60).map { ClickerSettings.nextLoopDelayMs(autoAimDefault, rng) }
        assertTrue(samples.all { it in 1200L..2000L })
        assertTrue("Expected varied random delays, got ${samples.toSet().size}", samples.toSet().size > 10)

        val fixedConfig = fastTap.copy(intervalMinMs = 1000L, intervalMaxMs = 1000L)
        assertEquals(1000L, ClickerSettings.nextLoopDelayMs(fixedConfig, rng))
    }

    @Test
    fun effectiveTapDurationMs_scalesDownSafelyForFastIntervals() {
        assertEquals(50L, ClickerSettings.effectiveTapDurationMs(1000L))
        assertEquals(50L, ClickerSettings.effectiveTapDurationMs(100L))
        assertEquals(25L, ClickerSettings.effectiveTapDurationMs(50L))
        assertEquals(20L, ClickerSettings.effectiveTapDurationMs(10L))
    }
}
