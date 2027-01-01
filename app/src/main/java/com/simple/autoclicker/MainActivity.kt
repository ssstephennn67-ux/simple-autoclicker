package com.simple.autoclicker

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.RangeSlider
import com.google.android.material.slider.Slider
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.system.exitProcess

class MainActivity : AppCompatActivity() {

    private lateinit var tvServiceStatus: TextView
    private lateinit var tvClickerMode: TextView
    private lateinit var btnOpenAccessibility: MaterialButton
    private lateinit var btnOpenAppInfo: MaterialButton
    private lateinit var btnTerminateApp: MaterialButton
    private lateinit var tvAndroid13Hint: TextView
    private lateinit var btnToggleOverlay: MaterialButton
    private lateinit var btnStopClicking: MaterialButton

    private lateinit var toggleActionType: MaterialButtonToggleGroup
    private lateinit var tvIntervalValue: TextView
    private lateinit var sliderIntervalRange: RangeSlider
    private lateinit var layoutSwipeSettings: LinearLayout
    private lateinit var switchAutoAimTeammate: MaterialSwitch
    private lateinit var tvAutoAimTip: TextView
    private lateinit var switchAimDebugOverlay: MaterialSwitch
    private lateinit var tvSwipeDistanceValue: TextView
    private lateinit var sliderSwipeDistance: Slider
    private lateinit var switchPerfectGauge: MaterialSwitch
    private lateinit var layoutPerfectTiming: LinearLayout
    private lateinit var tvPerfectReleaseValue: TextView
    private lateinit var sliderPerfectRelease: Slider
    private lateinit var layoutRawSwipeDuration: LinearLayout
    private lateinit var tvSwipeDurationValue: TextView
    private lateinit var sliderSwipeDuration: Slider

    private lateinit var cardTestArea: MaterialCardView
    private lateinit var tvTestCount: TextView
    private lateinit var tvTestSwipeDetail: TextView
    private lateinit var btnResetTestCount: MaterialButton

    private var currentConfig = ClickerConfig()
    private var isUpdatingSettingsUi = false
    private var isTerminating = false
    private val supportsAutoAimScreenshot = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    private var testTapCount = 0
    private var testSwipeCount = 0
    private var lastSwipeDistancePx = 0
    private var lastSwipeAngleDeg = 0
    private var lastSwipeDurationMs = 0L

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = true
        insetsController.isAppearanceLightNavigationBars = true

        val mainContainer = findViewById<LinearLayout>(R.id.mainContainer)
        val initialLeft = mainContainer.paddingLeft
        val initialTop = mainContainer.paddingTop
        val initialRight = mainContainer.paddingRight
        val initialBottom = mainContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(mainContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                initialLeft + insets.left,
                initialTop + insets.top,
                initialRight + insets.right,
                initialBottom + insets.bottom
            )
            windowInsets
        }

        tvServiceStatus = findViewById(R.id.tvServiceStatus)
        tvClickerMode = findViewById(R.id.tvClickerMode)
        btnOpenAccessibility = findViewById(R.id.btnOpenAccessibility)
        btnOpenAppInfo = findViewById(R.id.btnOpenAppInfo)
        btnTerminateApp = findViewById(R.id.btnTerminateApp)
        tvAndroid13Hint = findViewById(R.id.tvAndroid13Hint)
        btnToggleOverlay = findViewById(R.id.btnToggleOverlay)
        btnStopClicking = findViewById(R.id.btnStopClicking)

        toggleActionType = findViewById(R.id.toggleActionType)
        tvIntervalValue = findViewById(R.id.tvIntervalValue)
        sliderIntervalRange = findViewById(R.id.sliderIntervalRange)
        layoutSwipeSettings = findViewById(R.id.layoutSwipeSettings)
        switchAutoAimTeammate = findViewById(R.id.switchAutoAimTeammate)
        tvAutoAimTip = findViewById(R.id.tvAutoAimTip)
        switchAimDebugOverlay = findViewById(R.id.switchAimDebugOverlay)
        tvSwipeDistanceValue = findViewById(R.id.tvSwipeDistanceValue)
        sliderSwipeDistance = findViewById(R.id.sliderSwipeDistance)
        switchPerfectGauge = findViewById(R.id.switchPerfectGauge)
        layoutPerfectTiming = findViewById(R.id.layoutPerfectTiming)
        tvPerfectReleaseValue = findViewById(R.id.tvPerfectReleaseValue)
        sliderPerfectRelease = findViewById(R.id.sliderPerfectRelease)
        layoutRawSwipeDuration = findViewById(R.id.layoutRawSwipeDuration)
        tvSwipeDurationValue = findViewById(R.id.tvSwipeDurationValue)
        sliderSwipeDuration = findViewById(R.id.sliderSwipeDuration)

        cardTestArea = findViewById(R.id.cardTestArea)
        tvTestCount = findViewById(R.id.tvTestCount)
        tvTestSwipeDetail = findViewById(R.id.tvTestSwipeDetail)
        btnResetTestCount = findViewById(R.id.btnResetTestCount)

        btnOpenAccessibility.setOnClickListener {
            openSettingsIntent(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnOpenAppInfo.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            openSettingsIntent(intent)
        }

        btnTerminateApp.setOnClickListener {
            confirmTerminateApp()
        }

        btnToggleOverlay.setOnClickListener {
            val service = AutoClickerAccessibilityService.instance
            if (service == null) {
                Toast.makeText(this, R.string.toast_enable_service_first, Toast.LENGTH_SHORT).show()
                updateUi()
                return@setOnClickListener
            }
            if (AutoClickerAccessibilityService.isOverlayVisible) {
                service.hideOverlay()
            } else {
                service.showOverlay()
            }
            updateUi()
        }

        btnStopClicking.setOnClickListener {
            AutoClickerAccessibilityService.instance?.stopClickingAndReset()
            updateUi()
        }

        toggleActionType.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isUpdatingSettingsUi) return@addOnButtonCheckedListener
            val nextType = if (checkedId == R.id.btnModeSwipe) {
                ActionType.MONSTER_STRIKE_SWIPE
            } else {
                ActionType.TAP
            }
            applyConfigChange(currentConfig.copy(actionType = nextType))
        }

        sliderIntervalRange.setLabelFormatter { value ->
            ClickerSettings.formatIntervalLabel(value.roundToLong())
        }
        sliderIntervalRange.addOnChangeListener { slider, _, fromUser ->
            val vals = slider.values
            if (vals.size >= 2) {
                val minMs = vals[0].roundToLong()
                val maxMs = vals[1].roundToLong()
                updateIntervalRangeLabel(minMs, maxMs)
                if (fromUser && !isUpdatingSettingsUi) {
                    applyConfigChange(
                        currentConfig.copy(intervalMinMs = minMs, intervalMaxMs = maxMs),
                        renderSliders = false
                    )
                }
            }
        }

        val rangePresets = listOf(
            R.id.btnPresetRange1 to (200L to 500L),
            R.id.btnPresetRange2 to (500L to 1000L),
            R.id.btnPresetRange3 to (1000L to 2000L),
            R.id.btnPresetRange4 to (1500L to 3000L),
            R.id.btnPresetRange5 to (2000L to 4000L)
        )
        for ((buttonId, range) in rangePresets) {
            findViewById<MaterialButton>(buttonId).setOnClickListener {
                applyConfigChange(
                    currentConfig.copy(intervalMinMs = range.first, intervalMaxMs = range.second)
                )
            }
        }

        if (supportsAutoAimScreenshot) {
            switchAutoAimTeammate.isEnabled = true
            switchAimDebugOverlay.isEnabled = true
            tvAutoAimTip.setText(R.string.auto_aim_teammate_tip)
            switchAutoAimTeammate.setOnCheckedChangeListener { _, isChecked ->
                if (isUpdatingSettingsUi) return@setOnCheckedChangeListener
                applyConfigChange(currentConfig.copy(autoAimTeammateEnabled = isChecked))
            }
            switchAimDebugOverlay.setOnCheckedChangeListener { _, isChecked ->
                if (isUpdatingSettingsUi) return@setOnCheckedChangeListener
                applyConfigChange(currentConfig.copy(aimDebugOverlayEnabled = isChecked))
            }
        } else {
            switchAutoAimTeammate.isEnabled = false
            switchAutoAimTeammate.isChecked = false
            switchAimDebugOverlay.isEnabled = false
            switchAimDebugOverlay.isChecked = false
            tvAutoAimTip.setText(R.string.auto_aim_requires_android_11)
        }

        sliderSwipeDistance.addOnChangeListener { _, value, fromUser ->
            val distance = value.roundToInt()
            tvSwipeDistanceValue.text = getString(R.string.label_swipe_distance_value, distance)
            if (fromUser && !isUpdatingSettingsUi) {
                applyConfigChange(currentConfig.copy(swipeDistancePercent = distance), renderSliders = false)
            }
        }

        switchPerfectGauge.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingSettingsUi) return@setOnCheckedChangeListener
            applyConfigChange(currentConfig.copy(perfectGaugeEnabled = isChecked))
        }

        sliderPerfectRelease.addOnChangeListener { _, value, fromUser ->
            val releaseMs = value.roundToLong()
            tvPerfectReleaseValue.text = getString(R.string.label_perfect_release_value, releaseMs.toInt())
            if (fromUser && !isUpdatingSettingsUi) {
                applyConfigChange(currentConfig.copy(perfectReleaseMs = releaseMs), renderSliders = false)
            }
        }

        val perfectAdjustButtons = listOf(
            R.id.btnPerfectMinus50 to -50L,
            R.id.btnPerfectMinus10 to -10L,
            R.id.btnPerfectPlus10 to 10L,
            R.id.btnPerfectPlus50 to 50L
        )
        for ((buttonId, deltaMs) in perfectAdjustButtons) {
            findViewById<MaterialButton>(buttonId).setOnClickListener {
                applyConfigChange(
                    currentConfig.copy(perfectReleaseMs = currentConfig.perfectReleaseMs + deltaMs)
                )
            }
        }

        sliderSwipeDuration.addOnChangeListener { _, value, fromUser ->
            val durationMs = value.roundToLong()
            tvSwipeDurationValue.text = getString(R.string.label_swipe_duration_value, durationMs.toInt())
            if (fromUser && !isUpdatingSettingsUi) {
                applyConfigChange(currentConfig.copy(swipeDurationMs = durationMs), renderSliders = false)
            }
        }

        val swipeThresholdPx = 30f * resources.displayMetrics.density
        var downX = 0f
        var downY = 0f
        var downTimeMs = 0L

        cardTestArea.setOnClickListener {
            testTapCount += 1
            updateTestCountText()
        }

        cardTestArea.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    downTimeMs = event.eventTime
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }

                MotionEvent.ACTION_UP -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val distance = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    if (distance >= swipeThresholdPx) {
                        testSwipeCount += 1
                        lastSwipeDistancePx = distance.roundToInt()
                        val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
                        lastSwipeAngleDeg = (((deg + 360.0) % 360.0).roundToInt()) % 360
                        lastSwipeDurationMs = (event.eventTime - downTimeMs).coerceAtLeast(0L)
                        updateTestCountText()
                    } else {
                        v.performClick()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    true
                }

                else -> false
            }
        }

        btnResetTestCount.setOnClickListener {
            testTapCount = 0
            testSwipeCount = 0
            lastSwipeDistancePx = 0
            lastSwipeAngleDeg = 0
            lastSwipeDurationMs = 0L
            updateTestCountText()
        }

        syncConfigFromSource()
        renderSettingsUi()
        updateTestCountText()
    }

    override fun onResume() {
        super.onResume()
        syncConfigFromSource()
        renderSettingsUi()
        AutoClickerAccessibilityService.stateListener = {
            if (!isFinishing && !isDestroyed) {
                if (AutoClickerAccessibilityService.instance != null) {
                    val serviceConfig = AutoClickerAccessibilityService.currentConfig
                    if (serviceConfig != currentConfig) {
                        currentConfig = serviceConfig
                        renderSettingsUi()
                    }
                }
                updateUi()
            }
        }
        updateUi()
    }

    override fun onPause() {
        AutoClickerAccessibilityService.stateListener = null
        super.onPause()
    }

    private fun syncConfigFromSource() {
        currentConfig = if (AutoClickerAccessibilityService.instance != null) {
            ClickerSettings.normalizeConfig(AutoClickerAccessibilityService.currentConfig)
        } else {
            ClickerSettings.load(this)
        }
    }

    private fun applyConfigChange(newConfig: ClickerConfig, renderSliders: Boolean = true) {
        val normalized = ClickerSettings.normalizeConfig(newConfig)
        currentConfig = normalized
        ClickerSettings.save(this, normalized)
        AutoClickerAccessibilityService.instance?.updateConfig(normalized)
        if (renderSliders) {
            renderSettingsUi()
        } else {
            updateSwipeSubVisibility(normalized)
            updateUi()
        }
    }

    private fun renderSettingsUi() {
        val normalized = ClickerSettings.normalizeConfig(currentConfig)
        currentConfig = normalized
        isUpdatingSettingsUi = true
        try {
            val targetBtnId = if (normalized.actionType == ActionType.MONSTER_STRIKE_SWIPE) {
                R.id.btnModeSwipe
            } else {
                R.id.btnModeTap
            }
            if (toggleActionType.checkedButtonId != targetBtnId) {
                toggleActionType.check(targetBtnId)
            }
            sliderIntervalRange.values = listOf(
                normalized.intervalMinMs.toFloat(),
                normalized.intervalMaxMs.toFloat()
            )
            updateIntervalRangeLabel(normalized.intervalMinMs, normalized.intervalMaxMs)

            switchAutoAimTeammate.isChecked = supportsAutoAimScreenshot && normalized.autoAimTeammateEnabled
            switchAimDebugOverlay.isChecked = supportsAutoAimScreenshot && normalized.aimDebugOverlayEnabled

            sliderSwipeDistance.value = normalized.swipeDistancePercent.toFloat()
            tvSwipeDistanceValue.text = getString(
                R.string.label_swipe_distance_value,
                normalized.swipeDistancePercent
            )

            switchPerfectGauge.isChecked = normalized.perfectGaugeEnabled

            sliderPerfectRelease.value = normalized.perfectReleaseMs.toFloat()
            tvPerfectReleaseValue.text = getString(
                R.string.label_perfect_release_value,
                normalized.perfectReleaseMs.toInt()
            )

            sliderSwipeDuration.value = normalized.swipeDurationMs.toFloat()
            tvSwipeDurationValue.text = getString(
                R.string.label_swipe_duration_value,
                normalized.swipeDurationMs.toInt()
            )

            updateSwipeSubVisibility(normalized)
        } finally {
            isUpdatingSettingsUi = false
        }
        updateUi()
    }

    private fun updateSwipeSubVisibility(config: ClickerConfig) {
        val isSwipe = config.actionType == ActionType.MONSTER_STRIKE_SWIPE
        layoutSwipeSettings.visibility = if (isSwipe) View.VISIBLE else View.GONE
        switchAimDebugOverlay.visibility = if (supportsAutoAimScreenshot && config.autoAimTeammateEnabled) {
            View.VISIBLE
        } else {
            View.GONE
        }
        layoutPerfectTiming.visibility = if (config.perfectGaugeEnabled) View.VISIBLE else View.GONE
        layoutRawSwipeDuration.visibility = if (config.perfectGaugeEnabled) View.GONE else View.VISIBLE
    }

    private fun updateIntervalRangeLabel(minMs: Long, maxMs: Long) {
        val lo = minOf(minMs, maxMs)
        val hi = maxOf(minMs, maxMs)
        val label = ClickerSettings.formatIntervalRangeLabel(lo, hi)
        tvIntervalValue.text = if (lo == hi) {
            getString(R.string.label_interval_value, label, lo.toInt())
        } else {
            getString(R.string.label_interval_range_value, label, lo.toInt(), hi.toInt())
        }
    }

    private fun updateUi() {
        val serviceConnected = AutoClickerAccessibilityService.instance != null
        val serviceEnabledInSettings = isAccessibilityServiceEnabled()
        val enabled = serviceConnected || serviceEnabledInSettings

        if (enabled) {
            tvServiceStatus.setText(R.string.status_service_enabled)
            tvServiceStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_ok_bg))
            tvServiceStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok_text))
            btnOpenAccessibility.visibility = View.VISIBLE
            btnOpenAccessibility.setText(R.string.btn_accessibility_settings)
            btnOpenAppInfo.visibility = View.VISIBLE
            tvAndroid13Hint.visibility = View.GONE
        } else {
            tvServiceStatus.setText(R.string.status_service_disabled)
            tvServiceStatus.setBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
            tvServiceStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn_text))
            btnOpenAccessibility.visibility = View.VISIBLE
            btnOpenAccessibility.setText(R.string.btn_open_accessibility)
            btnOpenAppInfo.visibility = View.VISIBLE
            tvAndroid13Hint.visibility = View.VISIBLE
        }

        if (serviceConnected) {
            val visible = AutoClickerAccessibilityService.isOverlayVisible
            val mode = AutoClickerAccessibilityService.currentMode
            val count = AutoClickerAccessibilityService.clickCount
            val isSwipe = currentConfig.actionType == ActionType.MONSTER_STRIKE_SWIPE
            val intervalLabel = ClickerSettings.formatIntervalRangeLabel(
                currentConfig.intervalMinMs,
                currentConfig.intervalMaxMs
            )

            btnToggleOverlay.visibility = View.VISIBLE
            btnToggleOverlay.setText(if (visible) R.string.btn_hide_fab else R.string.btn_show_fab)

            if (!visible) {
                tvClickerMode.setText(R.string.status_overlay_hidden)
                btnStopClicking.visibility = View.GONE
            } else {
                when (mode) {
                    ClickerMode.IDLE -> {
                        tvClickerMode.setText(
                            if (isSwipe) R.string.status_mode_idle_swipe else R.string.status_mode_idle_tap
                        )
                        btnStopClicking.visibility = View.GONE
                    }

                    ClickerMode.POSITIONING -> {
                        tvClickerMode.setText(
                            if (isSwipe) {
                                R.string.status_mode_positioning_swipe
                            } else {
                                R.string.status_mode_positioning_tap
                            }
                        )
                        btnStopClicking.visibility = View.GONE
                    }

                    ClickerMode.RUNNING -> {
                        tvClickerMode.text = if (isSwipe && supportsAutoAimScreenshot && currentConfig.autoAimTeammateEnabled) {
                            val detail = if (currentConfig.perfectGaugeEnabled) {
                                "${currentConfig.perfectReleaseMs}ms"
                            } else {
                                intervalLabel
                            }
                            val aimStatusRes = when (AutoClickerAccessibilityService.lastAimStatus) {
                                AimStatus.NONE -> R.string.aim_status_pending
                                AimStatus.AIM_HIT -> R.string.aim_status_hit
                                AimStatus.AIM_NO_MATCH -> R.string.aim_status_no_match
                                AimStatus.PERMISSION_DENIED -> R.string.aim_status_permission_denied
                                AimStatus.RATE_LIMITED -> R.string.aim_status_rate_limited
                                AimStatus.SCREENSHOT_ERROR -> R.string.aim_status_error
                            }
                            getString(R.string.status_mode_running_swipe_aim, detail, getString(aimStatusRes), count)
                        } else if (isSwipe && currentConfig.perfectGaugeEnabled) {
                            getString(
                                R.string.status_mode_running_swipe_perfect,
                                currentConfig.perfectReleaseMs.toInt(),
                                count
                            )
                        } else if (isSwipe) {
                            getString(R.string.status_mode_running_swipe, intervalLabel, count)
                        } else {
                            getString(R.string.status_mode_running_tap, intervalLabel, count)
                        }
                        btnStopClicking.visibility = View.VISIBLE
                    }
                }
            }
        } else {
            btnToggleOverlay.visibility = View.GONE
            btnStopClicking.visibility = View.GONE
            tvClickerMode.setText(R.string.status_mode_waiting_service)
        }
    }

    private fun updateTestCountText() {
        tvTestCount.text = getString(R.string.test_area_counts, testTapCount, testSwipeCount)
        tvTestSwipeDetail.text = if (testSwipeCount > 0) {
            getString(
                R.string.test_area_swipe_detail,
                lastSwipeDistancePx,
                lastSwipeAngleDeg,
                lastSwipeDurationMs.toInt()
            )
        } else {
            getString(R.string.test_area_swipe_empty)
        }
    }

    private fun openSettingsIntent(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_settings_open_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponent = ComponentName(this, AutoClickerAccessibilityService::class.java)
            .flattenToString()
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(':').any { it.equals(expectedComponent, ignoreCase = true) }
    }

    private fun confirmTerminateApp() {
        if (isTerminating) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_terminate_title)
            .setMessage(R.string.dialog_terminate_message)
            .setNegativeButton(R.string.dialog_terminate_cancel, null)
            .setPositiveButton(R.string.dialog_terminate_confirm) { _, _ ->
                terminateAppCompletely()
            }
            .show()
    }

    private fun terminateAppCompletely() {
        if (isTerminating) return
        isTerminating = true
        btnTerminateApp.isEnabled = false
        AutoClickerAccessibilityService.stateListener = null
        AutoClickerAccessibilityService.instance?.terminateServiceCompletely()
        finishAndRemoveTask()
        // Allow binder IPC for disableSelf() and finishAndRemoveTask() to flush before exiting PID
        Handler(Looper.getMainLooper()).postDelayed(
            {
                Process.killProcess(Process.myPid())
                exitProcess(0)
            },
            250L
        )
    }
}
