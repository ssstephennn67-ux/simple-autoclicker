package com.simple.autoclicker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

class AutoClickerAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayController: OverlayController? = null

    private var isClicking = false
    @Volatile
    private var isGestureInFlight = false
    private var targetX = 0f
    private var targetY = 0f
    private var isScreenOffReceiverRegistered = false

    private val clickRunnable = object : Runnable {
        override fun run() {
            if (!isClicking) return
            if (isGestureInFlight) {
                mainHandler.postDelayed(this, 100L)
                return
            }
            val config = currentConfig
            performAction(config, targetX, targetY)
            if (isClicking) {
                mainHandler.postDelayed(this, ClickerSettings.effectiveLoopDelayMs(config))
            }
        }
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && isClicking) {
                stopClicking()
                overlayController?.resetToIdle()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        currentConfig = ClickerSettings.load(this)
        currentMode = ClickerMode.IDLE
        clickCount = 0

        registerScreenOffReceiver()

        overlayController = OverlayController(
            context = this,
            getConfig = { currentConfig },
            onToggleActionType = { toggleActionType() },
            onAdjustPerfectMs = { delta -> adjustPerfectReleaseMs(delta) },
            onStartClicking = { x, y -> startClicking(x, y) },
            onStopClicking = { stopClicking() },
            onOpenAppSettings = { openAppSettings() },
            onOverlayStateChanged = { visible, mode ->
                isOverlayVisible = visible
                currentMode = mode
                notifyStateChanged()
            }
        )
        overlayController?.showOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No accessibility events need processing for fixed-coordinate gestures
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayController?.onConfigurationChanged()
    }

    override fun onInterrupt() {
        stopClicking()
        overlayController?.resetToIdle()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    fun showOverlay() {
        overlayController?.showOverlay()
    }

    fun hideOverlay() {
        overlayController?.hideOverlay()
    }

    fun stopClickingAndReset() {
        stopClicking()
        overlayController?.resetToIdle()
    }

    fun updateConfig(newConfig: ClickerConfig) {
        val normalized = ClickerSettings.normalizeConfig(newConfig)
        currentConfig = normalized
        ClickerSettings.save(this, normalized)
        overlayController?.refreshConfigAppearance()
        notifyStateChanged()
    }

    fun adjustPerfectReleaseMs(deltaMs: Long) {
        updateConfig(currentConfig.copy(perfectReleaseMs = currentConfig.perfectReleaseMs + deltaMs))
    }

    private fun toggleActionType() {
        val nextType = if (currentConfig.actionType == ActionType.TAP) {
            ActionType.MONSTER_STRIKE_SWIPE
        } else {
            ActionType.TAP
        }
        updateConfig(currentConfig.copy(actionType = nextType))
    }

    private fun openAppSettings() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // Ignore if activity launch fails in restricted state
        }
    }

    private fun startClicking(x: Float, y: Float) {
        stopClicking()
        targetX = x
        targetY = y
        clickCount = 0
        isClicking = true
        currentMode = ClickerMode.RUNNING
        overlayController?.updateActionFeedback(0, null)
        notifyStateChanged()
        mainHandler.postDelayed(clickRunnable, ClickerSettings.effectiveLoopDelayMs(currentConfig))
    }

    private fun stopClicking() {
        val wasClicking = isClicking
        isClicking = false
        mainHandler.removeCallbacks(clickRunnable)
        if (wasClicking || currentMode == ClickerMode.RUNNING) {
            currentMode = ClickerMode.IDLE
            notifyStateChanged()
        }
    }

    private fun performAction(config: ClickerConfig, x: Float, y: Float) {
        if (config.actionType == ActionType.MONSTER_STRIKE_SWIPE) {
            val density = resources.displayMetrics.density
            val (screenW, screenH) = overlayController?.getCurrentScreenSize()
                ?: Pair(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
            val segment = ClickerGeometry.generateRandomSwipe(
                anchorX = x,
                anchorY = y,
                screenW = screenW,
                screenH = screenH,
                distancePercent = config.swipeDistancePercent,
                edgeMarginPx = 36f * density,
                verticalMarginPx = 56f * density,
                startJitterPx = 14f * density
            )
            if (config.perfectGaugeEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                dispatchTwoStagePerfectSwipe(segment, config.perfectReleaseMs)
            } else {
                val durationMs = if (config.perfectGaugeEnabled) {
                    config.perfectReleaseMs
                } else {
                    config.swipeDurationMs
                }
                val path = Path().apply {
                    moveTo(segment.startX, segment.startY)
                    lineTo(segment.endX, segment.endY)
                }
                dispatchSingleGesture(path, durationMs, segment.angleRad)
            }
        } else {
            val path = Path().apply {
                moveTo(x, y)
            }
            val tapDurationMs = ClickerSettings.effectiveTapDurationMs(config.intervalMs)
            dispatchSingleGesture(path, tapDurationMs, null)
        }
    }

    private fun dispatchTwoStagePerfectSwipe(segment: SwipeSegment, targetTotalMs: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val pullStartTimeMs = SystemClock.uptimeMillis()
        val pullPath = Path().apply {
            moveTo(segment.startX, segment.startY)
            lineTo(segment.endX, segment.endY)
        }
        val pullStroke = GestureDescription.StrokeDescription(
            pullPath,
            0L,
            ClickerSettings.PULL_STROKE_DURATION_MS,
            true
        )
        val pullGesture = GestureDescription.Builder()
            .addStroke(pullStroke)
            .build()

        isGestureInFlight = true
        val dispatchedPull = dispatchGesture(
            pullGesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    super.onCompleted(gestureDescription)
                    val holdPath = Path().apply {
                        moveTo(segment.endX, segment.endY)
                    }
                    if (!isClicking) {
                        // Always terminate a continued stroke so the virtual finger is released
                        val releaseStroke = pullStroke.continueStroke(holdPath, 0L, 10L, false)
                        val releaseGesture = GestureDescription.Builder()
                            .addStroke(releaseStroke)
                            .build()
                        val released = dispatchGesture(
                            releaseGesture,
                            object : GestureResultCallback() {
                                override fun onCompleted(gestureDescription: GestureDescription?) {
                                    super.onCompleted(gestureDescription)
                                    isGestureInFlight = false
                                }

                                override fun onCancelled(gestureDescription: GestureDescription?) {
                                    super.onCancelled(gestureDescription)
                                    isGestureInFlight = false
                                }
                            },
                            mainHandler
                        )
                        if (!released) {
                            isGestureInFlight = false
                        }
                        return
                    }

                    val elapsed = SystemClock.uptimeMillis() - pullStartTimeMs
                    val remainingHoldMs = ClickerSettings.computeRemainingHoldMs(
                        targetTotalMs = targetTotalMs,
                        elapsedSincePullStartMs = elapsed
                    )
                    val holdStroke = pullStroke.continueStroke(holdPath, 0L, remainingHoldMs, false)
                    val holdGesture = GestureDescription.Builder()
                        .addStroke(holdStroke)
                        .build()

                    val dispatchedHold = dispatchGesture(
                        holdGesture,
                        object : GestureResultCallback() {
                            override fun onCompleted(gestureDescription: GestureDescription?) {
                                super.onCompleted(gestureDescription)
                                isGestureInFlight = false
                                if (isClicking) {
                                    clickCount += 1
                                    overlayController?.updateActionFeedback(clickCount, segment.angleRad)
                                    notifyStateChanged()
                                }
                            }

                            override fun onCancelled(gestureDescription: GestureDescription?) {
                                super.onCancelled(gestureDescription)
                                isGestureInFlight = false
                            }
                        },
                        mainHandler
                    )
                    if (!dispatchedHold) {
                        isGestureInFlight = false
                    }
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    super.onCancelled(gestureDescription)
                    isGestureInFlight = false
                }
            },
            mainHandler
        )
        if (!dispatchedPull) {
            isGestureInFlight = false
        }
    }

    private fun dispatchSingleGesture(path: Path, durationMs: Long, swipeAngleRad: Float?) {
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        isGestureInFlight = true
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    super.onCompleted(gestureDescription)
                    isGestureInFlight = false
                    if (isClicking) {
                        clickCount += 1
                        overlayController?.updateActionFeedback(clickCount, swipeAngleRad)
                        notifyStateChanged()
                    }
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    super.onCancelled(gestureDescription)
                    isGestureInFlight = false
                }
            },
            mainHandler
        )
        if (!dispatched) {
            isGestureInFlight = false
        }
    }

    private fun registerScreenOffReceiver() {
        if (isScreenOffReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isScreenOffReceiverRegistered = true
    }

    private fun unregisterScreenOffReceiver() {
        if (!isScreenOffReceiverRegistered) return
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: Exception) {
            // Ignore if already unregistered
        }
        isScreenOffReceiverRegistered = false
    }

    private fun cleanup() {
        stopClicking()
        isGestureInFlight = false
        unregisterScreenOffReceiver()
        overlayController?.destroy()
        overlayController = null
        isOverlayVisible = false
        currentMode = ClickerMode.IDLE
        clickCount = 0
        if (instance === this) {
            instance = null
        }
        notifyStateChanged()
    }

    companion object {
        @Volatile
        var instance: AutoClickerAccessibilityService? = null
            private set

        @Volatile
        var currentConfig: ClickerConfig = ClickerConfig()
            private set

        @Volatile
        var currentMode: ClickerMode = ClickerMode.IDLE
            private set

        @Volatile
        var clickCount: Int = 0
            private set

        @Volatile
        var isOverlayVisible: Boolean = false
            private set

        var stateListener: (() -> Unit)? = null

        private fun notifyStateChanged() {
            stateListener?.let { listener ->
                Handler(Looper.getMainLooper()).post(listener)
            }
        }
    }
}
