package com.simple.autoclicker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

class AutoClickerAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val visionExecutor = Executors.newSingleThreadExecutor()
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
        lastAimStatus = AimStatus.NONE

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
        if (!visionExecutor.isShutdown) {
            visionExecutor.shutdownNow()
        }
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

    fun terminateServiceCompletely() {
        cleanup()
        if (!visionExecutor.isShutdown) {
            visionExecutor.shutdownNow()
        }
        try {
            disableSelf()
        } catch (_: Exception) {
            // Ignore if service is already disconnected
        }
        try {
            stopSelf()
        } catch (_: Exception) {
            // Ignore if service is already stopped
        }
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
        lastAimStatus = AimStatus.NONE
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
        overlayController?.clearAimDebugOverlay()
        if (wasClicking || currentMode == ClickerMode.RUNNING) {
            currentMode = ClickerMode.IDLE
            notifyStateChanged()
        }
    }

    private fun performAction(config: ClickerConfig, x: Float, y: Float) {
        if (config.actionType == ActionType.MONSTER_STRIKE_SWIPE) {
            if (config.autoAimTeammateEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                performAutoAimSwipe(config, x, y)
            } else {
                lastAimStatus = AimStatus.NONE
                val segment = buildRandomSegment(config, x, y)
                dispatchSwipeSegment(config, segment)
            }
        } else {
            lastAimStatus = AimStatus.NONE
            val path = Path().apply {
                moveTo(x, y)
            }
            val tapDurationMs = ClickerSettings.effectiveTapDurationMs(config.intervalMs)
            dispatchSingleGesture(path, tapDurationMs, null)
        }
    }

    private fun performAutoAimSwipe(config: ClickerConfig, anchorX: Float, anchorY: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (visionExecutor.isShutdown) return

        isGestureInFlight = true
        val hadDebugOverlay = overlayController?.clearAimDebugOverlay() ?: false
        if (hadDebugOverlay) {
            // Give SurfaceFlinger a brief frame after removing debug rings so screenshots stay clean
            mainHandler.postDelayed(
                {
                    if (!isClicking) {
                        isGestureInFlight = false
                        return@postDelayed
                    }
                    captureAndDispatchAutoAim(anchorX, anchorY)
                },
                50L
            )
        } else {
            captureAndDispatchAutoAim(anchorX, anchorY)
        }
    }

    private fun captureAndDispatchAutoAim(anchorX: Float, anchorY: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            isGestureInFlight = false
            return
        }
        if (visionExecutor.isShutdown) {
            isGestureInFlight = false
            return
        }

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                visionExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        val aim = analyzeScreenshotResult(result)
                        mainHandler.post {
                            if (!isClicking) {
                                isGestureInFlight = false
                                return@post
                            }
                            val activeConfig = currentConfig
                            val segment = if (aim != null) {
                                lastAimStatus = AimStatus.AIM_HIT
                                overlayController?.updateAimStatus(AimStatus.AIM_HIT, aim)
                                notifyStateChanged()
                                buildDirectedSegment(activeConfig, anchorX, anchorY, aim.pullAngleRad)
                            } else {
                                lastAimStatus = AimStatus.AIM_NO_MATCH
                                overlayController?.updateAimStatus(AimStatus.AIM_NO_MATCH, null)
                                notifyStateChanged()
                                buildRandomSegment(activeConfig, anchorX, anchorY)
                            }
                            dispatchSwipeSegment(activeConfig, segment)
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        val status = mapScreenshotError(errorCode)
                        mainHandler.post {
                            if (!isClicking) {
                                isGestureInFlight = false
                                return@post
                            }
                            lastAimStatus = status
                            overlayController?.updateAimStatus(status, null)
                            notifyStateChanged()
                            val segment = buildRandomSegment(currentConfig, anchorX, anchorY)
                            dispatchSwipeSegment(currentConfig, segment)
                        }
                    }
                }
            )
        } catch (e: Exception) {
            val status = if (e is SecurityException) {
                AimStatus.PERMISSION_DENIED
            } else {
                AimStatus.SCREENSHOT_ERROR
            }
            lastAimStatus = status
            overlayController?.updateAimStatus(status, null)
            notifyStateChanged()
            val segment = buildRandomSegment(currentConfig, anchorX, anchorY)
            dispatchSwipeSegment(currentConfig, segment)
        }
    }

    private fun mapScreenshotError(errorCode: Int): AimStatus {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            when (errorCode) {
                ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> AimStatus.PERMISSION_DENIED
                ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> AimStatus.RATE_LIMITED
                else -> AimStatus.SCREENSHOT_ERROR
            }
        } else {
            AimStatus.SCREENSHOT_ERROR
        }
    }

    private fun analyzeScreenshotResult(result: ScreenshotResult): AimResult? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val hwBuffer = result.hardwareBuffer
        var hwBitmap: Bitmap? = null
        var swBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null
        return try {
            hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, result.colorSpace) ?: return null
            swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            val targetW = VISION_WIDTH_PX
            val targetH = max(1, (swBitmap.height * (targetW.toFloat() / max(1, swBitmap.width))).roundToInt())
            scaledBitmap = if (swBitmap.width == targetW && swBitmap.height == targetH) {
                swBitmap
            } else {
                Bitmap.createScaledBitmap(swBitmap, targetW, targetH, true)
            }
            val pixels = IntArray(targetW * targetH)
            scaledBitmap.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
            MonsterStrikeVision.analyzeFrame(pixels, targetW, targetH)
        } catch (_: Exception) {
            null
        } finally {
            if (scaledBitmap != null && scaledBitmap !== swBitmap && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
            if (swBitmap != null && !swBitmap.isRecycled) {
                swBitmap.recycle()
            }
            if (hwBitmap != null && !hwBitmap.isRecycled) {
                hwBitmap.recycle()
            }
            hwBuffer.close()
        }
    }

    private fun buildRandomSegment(config: ClickerConfig, anchorX: Float, anchorY: Float): SwipeSegment {
        val density = resources.displayMetrics.density
        val (screenW, screenH) = overlayController?.getCurrentScreenSize()
            ?: Pair(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        return ClickerGeometry.generateRandomSwipe(
            anchorX = anchorX,
            anchorY = anchorY,
            screenW = screenW,
            screenH = screenH,
            distancePercent = config.swipeDistancePercent,
            edgeMarginPx = 36f * density,
            verticalMarginPx = 56f * density,
            startJitterPx = 14f * density
        )
    }

    private fun buildDirectedSegment(
        config: ClickerConfig,
        anchorX: Float,
        anchorY: Float,
        pullAngleRad: Float
    ): SwipeSegment {
        val density = resources.displayMetrics.density
        val (screenW, screenH) = overlayController?.getCurrentScreenSize()
            ?: Pair(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        return ClickerGeometry.generateDirectedSwipe(
            anchorX = anchorX,
            anchorY = anchorY,
            pullAngleRad = pullAngleRad,
            screenW = screenW,
            screenH = screenH,
            distancePercent = config.swipeDistancePercent,
            edgeMarginPx = 36f * density,
            verticalMarginPx = 56f * density
        )
    }

    private fun dispatchSwipeSegment(config: ClickerConfig, segment: SwipeSegment) {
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
        lastAimStatus = AimStatus.NONE
        if (instance === this) {
            instance = null
        }
        notifyStateChanged()
    }

    companion object {
        private const val VISION_WIDTH_PX = 270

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

        @Volatile
        var lastAimStatus: AimStatus = AimStatus.NONE
            private set

        val lastAimHit: Boolean
            get() = lastAimStatus == AimStatus.AIM_HIT

        var stateListener: (() -> Unit)? = null

        private fun notifyStateChanged() {
            stateListener?.let { listener ->
                Handler(Looper.getMainLooper()).post(listener)
            }
        }
    }
}
