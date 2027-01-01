package com.simple.autoclicker

import org.junit.Assert.assertEquals
import org.junit.Test

class ClickerSettingsTest {

    @Test
    fun normalizeConfig_clampsAndSnapsToSliderSteps() {
        val low = ClickerSettings.normalizeConfig(
            ClickerConfig(
                actionType = ActionType.TAP,
                intervalMs = 15L,
                swipeDurationMs = 50L,
                swipeDistancePercent = 3,
                perfectReleaseMs = 120L
            )
        )
        assertEquals(100L, low.intervalMs)
        assertEquals(120L, low.swipeDurationMs)
        assertEquals(15, low.swipeDistancePercent)
        assertEquals(300L, low.perfectReleaseMs)

        val mid = ClickerSettings.normalizeConfig(
            ClickerConfig(
                actionType = ActionType.MONSTER_STRIKE_SWIPE,
                intervalMs = 1249L,
                swipeDurationMs = 271L,
                swipeDistancePercent = 32,
                perfectReleaseMs = 716L
            )
        )
        assertEquals(1200L, mid.intervalMs)
        assertEquals(280L, mid.swipeDurationMs)
        assertEquals(30, mid.swipeDistancePercent)
        assertEquals(720L, mid.perfectReleaseMs)

        val high = ClickerSettings.normalizeConfig(
            ClickerConfig(
                actionType = ActionType.MONSTER_STRIKE_SWIPE,
                intervalMs = 99999L,
                swipeDurationMs = 2000L,
                swipeDistancePercent = 99,
                perfectReleaseMs = 9999L
            )
        )
        assertEquals(10000L, high.intervalMs)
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
    }

    @Test
    fun formatRunningOverlayLabel_reflectsAimStatusAndModes() {
        val tapConfig = ClickerConfig(actionType = ActionType.TAP, intervalMs = 1000L)
        assertEquals("1s · 3", ClickerSettings.formatRunningOverlayLabel(tapConfig, 3, AimStatus.AIM_HIT))

        val aimPerfect = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMs = 1200L,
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

        val aimNoPerfect = aimPerfect.copy(perfectGaugeEnabled = false, intervalMs = 1500L)
        assertEquals("✓瞄準 1.5s · 2", ClickerSettings.formatRunningOverlayLabel(aimNoPerfect, 2, AimStatus.AIM_HIT))

        assertEquals(
            "P 700ms · 2",
            ClickerSettings.formatRunningOverlayLabel(aimPerfect, 2, AimStatus.AIM_HIT, autoAimSupported = false)
        )
        assertEquals(
            "亂拉 1.5s · 2",
            ClickerSettings.formatRunningOverlayLabel(aimNoPerfect, 2, AimStatus.AIM_HIT, autoAimSupported = false)
        )

        val noAimPerfect = aimPerfect.copy(autoAimTeammateEnabled = false)
        val noAimRaw = noAimPerfect.copy(perfectGaugeEnabled = false, intervalMs = 1500L)
        assertEquals("P 700ms · 2", ClickerSettings.formatRunningOverlayLabel(noAimPerfect, 2, AimStatus.AIM_HIT))
        assertEquals("亂拉 1.5s · 2", ClickerSettings.formatRunningOverlayLabel(noAimRaw, 2, AimStatus.AIM_HIT))
    }

    @Test
    fun effectiveLoopDelayMs_padsPerfectAndRawSwipeModes() {
        val fastTap = ClickerConfig(
            actionType = ActionType.TAP,
            intervalMs = 200L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L
        )
        assertEquals(200L, ClickerSettings.effectiveLoopDelayMs(fastTap))

        val fastRawSwipe = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMs = 200L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = false,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = false
        )
        assertEquals(460L, ClickerSettings.effectiveLoopDelayMs(fastRawSwipe))

        val fastPerfectSwipe = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMs = 500L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = false
        )
        assertEquals(900L, ClickerSettings.effectiveLoopDelayMs(fastPerfectSwipe))

        val autoAimFast = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMs = 300L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = true
        )
        assertEquals(1200L, ClickerSettings.effectiveLoopDelayMs(autoAimFast))

        val slowPerfectSwipe = ClickerConfig(
            actionType = ActionType.MONSTER_STRIKE_SWIPE,
            intervalMs = 1500L,
            swipeDurationMs = 260L,
            perfectGaugeEnabled = true,
            perfectReleaseMs = 700L,
            autoAimTeammateEnabled = true
        )
        assertEquals(1500L, ClickerSettings.effectiveLoopDelayMs(slowPerfectSwipe))
    }

    @Test
    fun effectiveTapDurationMs_scalesDownSafelyForFastIntervals() {
        assertEquals(50L, ClickerSettings.effectiveTapDurationMs(1000L))
        assertEquals(50L, ClickerSettings.effectiveTapDurationMs(100L))
        assertEquals(25L, ClickerSettings.effectiveTapDurationMs(50L))
        assertEquals(20L, ClickerSettings.effectiveTapDurationMs(10L))
    }
}
