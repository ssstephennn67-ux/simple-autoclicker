package com.simple.autoclicker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

class AutoClickerAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayController: OverlayController? = null

    private var isClicking = false
    private var targetX = 0f
    private var targetY = 0f
    private var isScreenOffReceiverRegistered = false

    private val clickRunnable = object : Runnable {
        override fun run() {
            if (!isClicking) return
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
        val gesture: GestureDescription
        val swipeAngleRad: Float?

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
            val path = Path().apply {
                moveTo(segment.startX, segment.startY)
                lineTo(segment.endX, segment.endY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, config.swipeDurationMs)
            gesture = GestureDescription.Builder()
                .addStroke(stroke)
                .build()
            swipeAngleRad = segment.angleRad
        } else {
            val path = Path().apply {
                moveTo(x, y)
            }
            val tapDurationMs = ClickerSettings.effectiveTapDurationMs(config.intervalMs)
            val stroke = GestureDescription.StrokeDescription(path, 0L, tapDurationMs)
            gesture = GestureDescription.Builder()
                .addStroke(stroke)
                .build()
            swipeAngleRad = null
        }

        dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    super.onCompleted(gestureDescription)
                    if (isClicking) {
                        clickCount += 1
                        overlayController?.updateActionFeedback(clickCount, swipeAngleRad)
                        notifyStateChanged()
                    }
                }
            },
            mainHandler
        )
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
