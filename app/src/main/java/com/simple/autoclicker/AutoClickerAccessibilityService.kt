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
            performTap(targetX, targetY)
            if (isClicking) {
                mainHandler.postDelayed(this, CLICK_INTERVAL_MS)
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
        currentMode = ClickerMode.IDLE
        clickCount = 0

        registerScreenOffReceiver()

        overlayController = OverlayController(
            context = this,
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
        // No accessibility events need processing for fixed-coordinate tapping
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
        overlayController?.updateClickCount(0)
        notifyStateChanged()
        mainHandler.postDelayed(clickRunnable, CLICK_INTERVAL_MS)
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

    private fun performTap(x: Float, y: Float) {
        val path = Path().apply {
            moveTo(x, y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    super.onCompleted(gestureDescription)
                    if (isClicking) {
                        clickCount += 1
                        overlayController?.updateClickCount(clickCount)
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
        const val CLICK_INTERVAL_MS = 1000L
        const val TAP_DURATION_MS = 50L

        @Volatile
        var instance: AutoClickerAccessibilityService? = null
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
