package com.simple.autoclicker

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.roundToInt

class OverlayController(
    private val context: Context,
    private val getConfig: () -> ClickerConfig,
    private val onToggleActionType: () -> Unit,
    private val onAdjustPerfectMs: (deltaMs: Long) -> Unit,
    private val onStartClicking: (x: Float, y: Float) -> Unit,
    private val onStopClicking: () -> Unit,
    private val onOpenAppSettings: () -> Unit,
    private val onOverlayStateChanged: (visible: Boolean, mode: ClickerMode) -> Unit
) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong()

    private val fabSizePx = dp(56)
    private val targetBoxSizePx = dp(84)
    private val fabAvoidMarginPx = dp(16)

    private var controlView: View? = null
    private var controlParams: WindowManager.LayoutParams? = null
    private var idleFabView: FrameLayout? = null
    private var modeToggleBtnView: TextView? = null
    private var runningCountView: TextView? = null
    private var runningCountBg: GradientDrawable? = null
    private var runningTuneRow: LinearLayout? = null
    private var lastActionCount = 0
    private var lastAimStatus: AimStatus = AimStatus.NONE

    private var targetBoxView: TargetBoxView? = null
    private var targetParams: WindowManager.LayoutParams? = null
    private var aimDebugOverlayView: AimDebugOverlayView? = null

    private var isOverlayVisible = false
    private var currentMode = ClickerMode.IDLE

    private var savedIdleFabX: Int? = null
    private var savedIdleFabY: Int? = null

    fun showOverlay() {
        if (isOverlayVisible) return
        isOverlayVisible = true
        enterIdleMode()
    }

    fun hideOverlay() {
        if (!isOverlayVisible && controlView == null && targetBoxView == null) return
        if (currentMode == ClickerMode.RUNNING) {
            onStopClicking()
        }
        clearAimDebugOverlay()
        lastAimStatus = AimStatus.NONE
        removeTargetBox()
        removeControlView()
        currentMode = ClickerMode.IDLE
        isOverlayVisible = false
        onOverlayStateChanged(false, currentMode)
    }

    fun resetToIdle() {
        if (!isOverlayVisible) return
        enterIdleMode()
    }

    fun getCurrentScreenSize(): Pair<Int, Int> = getScreenSize()

    fun clearAimDebugOverlay(): Boolean {
        val debugView = aimDebugOverlayView ?: return false
        debugView.clearAndCancel()
        safeRemoveView(debugView)
        aimDebugOverlayView = null
        return true
    }

    fun updateAimStatus(status: AimStatus, aimResult: AimResult?) {
        lastAimStatus = status
        if (currentMode != ClickerMode.RUNNING) return
        val config = getConfig()
        runningCountView?.text = formatRunningLabel(config, lastActionCount)
        runningCountBg?.setColor(runningPillColor(config, status))
        if (status == AimStatus.AIM_HIT && aimResult != null && config.aimDebugOverlayEnabled) {
            showAimDebugOverlay(aimResult)
        } else {
            clearAimDebugOverlay()
        }
    }

    fun refreshConfigAppearance() {
        val config = getConfig()
        when (currentMode) {
            ClickerMode.IDLE -> {
                idleFabView?.background = createOvalBackground(modeAccentColor(config.actionType))
                idleFabView?.contentDescription = if (config.actionType == ActionType.MONSTER_STRIKE_SWIPE) {
                    "選擇彈珠亂拉位置"
                } else {
                    "選擇連點位置"
                }
            }

            ClickerMode.POSITIONING -> {
                targetBoxView?.setActionType(config.actionType)
                targetBoxView?.contentDescription = if (config.actionType == ActionType.MONSTER_STRIKE_SWIPE) {
                    "彈珠亂拉起始方框"
                } else {
                    "連點目標方框"
                }
                modeToggleBtnView?.let { btn ->
                    btn.text = modeToggleLabel(config)
                    btn.background = createPillBackground(modeAccentColor(config.actionType))
                }
            }

            ClickerMode.RUNNING -> {
                targetBoxView?.setActionType(config.actionType)
                runningCountView?.text = formatRunningLabel(config, lastActionCount)
                runningCountBg?.setColor(runningPillColor(config, lastAimStatus))
                runningTuneRow?.visibility = if (isPerfectTimingActive(config)) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
                if (!config.aimDebugOverlayEnabled ||
                    !config.autoAimTeammateEnabled ||
                    config.actionType != ActionType.MONSTER_STRIKE_SWIPE
                ) {
                    clearAimDebugOverlay()
                }
            }
        }
    }

    fun updateActionFeedback(count: Int, swipeAngleRad: Float? = null) {
        lastActionCount = count
        if (currentMode != ClickerMode.RUNNING) return
        runningCountView?.text = formatRunningLabel(getConfig(), count)
        if (swipeAngleRad != null) {
            targetBoxView?.pulseSwipeFeedback(swipeAngleRad)
        } else {
            targetBoxView?.pulseTapFeedback()
        }
    }

    fun onConfigurationChanged() {
        if (!isOverlayVisible) return
        val (screenW, screenH) = getScreenSize()
        controlView?.let { view ->
            controlParams?.let { params ->
                val w = if (view.width > 0) view.width else fabSizePx
                val h = if (view.height > 0) view.height else fabSizePx
                val clamped = ClickerGeometry.clampTopLeft(params.x, params.y, w, h, screenW, screenH)
                params.x = clamped.x
                params.y = clamped.y
                safeUpdateViewLayout(view, params)
                if (currentMode == ClickerMode.IDLE) {
                    savedIdleFabX = clamped.x
                    savedIdleFabY = clamped.y
                }
            }
        }
        targetBoxView?.let { box ->
            targetParams?.let { params ->
                val clamped = ClickerGeometry.clampTopLeft(
                    params.x,
                    params.y,
                    targetBoxSizePx,
                    targetBoxSizePx,
                    screenW,
                    screenH
                )
                params.x = clamped.x
                params.y = clamped.y
                safeUpdateViewLayout(box, params)
            }
        }
    }

    fun destroy() {
        clearAimDebugOverlay()
        lastAimStatus = AimStatus.NONE
        removeTargetBox()
        removeControlView()
        isOverlayVisible = false
        currentMode = ClickerMode.IDLE
    }

    private fun showAimDebugOverlay(aim: AimResult) {
        clearAimDebugOverlay()
        val (screenW, screenH) = getScreenSize()
        val debugView = AimDebugOverlayView(context)
        val params = createOverlayParams(
            width = screenW,
            height = screenH,
            x = 0,
            y = 0,
            touchable = false
        )
        safeAddView(debugView, params)
        aimDebugOverlayView = debugView
        debugView.showAim(aim, screenW, screenH) {
            if (aimDebugOverlayView === debugView) {
                clearAimDebugOverlay()
            }
        }
    }

    private fun enterIdleMode() {
        clearAimDebugOverlay()
        lastAimStatus = AimStatus.NONE
        removeTargetBox()
        removeControlView()
        currentMode = ClickerMode.IDLE

        val config = getConfig()
        val (screenW, screenH) = getScreenSize()
        val initialX = savedIdleFabX ?: (screenW - fabSizePx - dp(20))
        val initialY = savedIdleFabY ?: ((screenH * 0.45f).roundToInt())
        val clamped = ClickerGeometry.clampTopLeft(initialX, initialY, fabSizePx, fabSizePx, screenW, screenH)
        savedIdleFabX = clamped.x
        savedIdleFabY = clamped.y

        val fabView = createCircularFab(
            backgroundColor = modeAccentColor(config.actionType),
            iconRes = R.drawable.ic_fab_target,
            contentDescription = if (config.actionType == ActionType.MONSTER_STRIKE_SWIPE) {
                "選擇彈珠亂拉位置"
            } else {
                "選擇連點位置"
            }
        )
        val params = createOverlayParams(
            width = fabSizePx,
            height = fabSizePx,
            x = clamped.x,
            y = clamped.y,
            touchable = true
        )

        attachDragAndTapListener(
            view = fabView,
            params = params,
            onPositionChanged = { newX, newY ->
                savedIdleFabX = newX
                savedIdleFabY = newY
            },
            onTap = {
                enterPositioningMode()
            },
            onLongPress = {
                onOpenAppSettings()
            }
        )

        controlView = fabView
        controlParams = params
        idleFabView = fabView
        modeToggleBtnView = null
        runningCountView = null
        safeAddView(fabView, params)
        onOverlayStateChanged(true, currentMode)
    }

    private fun enterPositioningMode() {
        clearAimDebugOverlay()
        lastAimStatus = AimStatus.NONE
        removeControlView()
        removeTargetBox()
        currentMode = ClickerMode.POSITIONING

        val config = getConfig()
        val (screenW, screenH) = getScreenSize()

        // Window B: draggable square target box centered on screen
        val boxX = ((screenW - targetBoxSizePx) / 2f).roundToInt()
        val boxY = ((screenH - targetBoxSizePx) / 2f).roundToInt()
        val boxClamped = ClickerGeometry.clampTopLeft(boxX, boxY, targetBoxSizePx, targetBoxSizePx, screenW, screenH)
        val boxView = TargetBoxView(context).apply {
            setActionType(config.actionType)
            setLocked(false)
            alpha = 1f
            contentDescription = if (config.actionType == ActionType.MONSTER_STRIKE_SWIPE) {
                "彈珠亂拉起始方框"
            } else {
                "連點目標方框"
            }
        }
        val boxParams = createOverlayParams(
            width = targetBoxSizePx,
            height = targetBoxSizePx,
            x = boxClamped.x,
            y = boxClamped.y,
            touchable = true
        )
        attachDragAndTapListener(
            view = boxView,
            params = boxParams,
            onPositionChanged = null,
            onTap = null
        )
        targetBoxView = boxView
        targetParams = boxParams
        safeAddView(boxView, boxParams)

        // Window A: draggable floating pill bar with Mode toggle / Confirm / Cancel buttons
        val controlBar = createPositioningBar(
            config = config,
            onToggleMode = {
                onToggleActionType()
                refreshConfigAppearance()
            },
            onConfirm = { enterRunningMode() },
            onCancel = { enterIdleMode() }
        )
        controlBar.measure(
            View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST)
        )
        val barW = controlBar.measuredWidth
        val barH = controlBar.measuredHeight
        val barX = ((screenW - barW) / 2f).roundToInt()
        val barY = (screenH * 0.78f - barH / 2f).roundToInt()
        val barClamped = ClickerGeometry.clampTopLeft(barX, barY, barW, barH, screenW, screenH)

        val barParams = createOverlayParams(
            width = WindowManager.LayoutParams.WRAP_CONTENT,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = barClamped.x,
            y = barClamped.y,
            touchable = true
        )
        attachDragAndTapListener(
            view = controlBar,
            params = barParams,
            onPositionChanged = null,
            onTap = null
        )
        controlView = controlBar
        controlParams = barParams
        idleFabView = null
        runningCountView = null
        safeAddView(controlBar, barParams)
        onOverlayStateChanged(true, currentMode)
    }

    private fun enterRunningMode() {
        val boxView = targetBoxView ?: run {
            enterIdleMode()
            return
        }
        val boxParams = targetParams ?: run {
            enterIdleMode()
            return
        }

        val config = getConfig()
        val (screenW, screenH) = getScreenSize()
        val loc = IntArray(2)
        boxView.getLocationOnScreen(loc)
        val boxW = if (boxView.width > 0) boxView.width else targetBoxSizePx
        val boxH = if (boxView.height > 0) boxView.height else targetBoxSizePx
        val rawCenterX = if (boxView.width > 0) loc[0] + boxW / 2f else boxParams.x + boxW / 2f
        val rawCenterY = if (boxView.height > 0) loc[1] + boxH / 2f else boxParams.y + boxH / 2f
        val tapPoint = ClickerGeometry.clampTapPoint(rawCenterX, rawCenterY, screenW, screenH)

        // Make target box touch pass-through so synthetic gestures hit underlying apps
        boxView.setOnTouchListener(null)
        boxView.setActionType(config.actionType)
        boxView.setLocked(true)
        boxView.alpha = if (
            config.actionType == ActionType.MONSTER_STRIKE_SWIPE && config.autoAimTeammateEnabled
        ) {
            0.45f
        } else {
            0.7f
        }
        boxParams.flags = createFlags(touchable = false)
        safeUpdateViewLayout(boxView, boxParams)

        // Replace control bar with red Stop FAB + compact counter pill
        clearAimDebugOverlay()
        lastAimStatus = AimStatus.NONE
        removeControlView()
        currentMode = ClickerMode.RUNNING
        lastActionCount = 0

        val (stopContainer, stopFab) = createRunningStopView(config)
        stopContainer.measure(
            View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST)
        )
        val stopW = stopContainer.measuredWidth.coerceAtLeast(fabSizePx)
        val stopH = stopContainer.measuredHeight.coerceAtLeast(fabSizePx)

        val baseFabX = savedIdleFabX ?: (screenW - stopW - dp(20))
        val baseFabY = savedIdleFabY ?: ((screenH * 0.45f).roundToInt())
        val safePos = ClickerGeometry.avoidOverlapForFab(
            fabX = baseFabX,
            fabY = baseFabY,
            fabW = stopW,
            fabH = stopH,
            tapX = tapPoint.x,
            tapY = tapPoint.y,
            screenW = screenW,
            screenH = screenH,
            marginPx = fabAvoidMarginPx
        )

        val stopParams = createOverlayParams(
            width = WindowManager.LayoutParams.WRAP_CONTENT,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = safePos.x,
            y = safePos.y,
            touchable = true
        )
        attachDragAndTapListener(
            view = stopFab,
            params = stopParams,
            onPositionChanged = { newX, newY ->
                savedIdleFabX = newX
                savedIdleFabY = newY
            },
            onTap = {
                onStopClicking()
                enterIdleMode()
            },
            onLongPress = {
                onOpenAppSettings()
            },
            windowRootView = stopContainer
        )

        controlView = stopContainer
        controlParams = stopParams
        idleFabView = null
        modeToggleBtnView = null
        safeAddView(stopContainer, stopParams)

        onOverlayStateChanged(true, currentMode)
        onStartClicking(tapPoint.x, tapPoint.y)
    }

    private fun createCircularFab(
        backgroundColor: Int,
        iconRes: Int,
        contentDescription: String
    ): FrameLayout {
        val icon = ImageView(context).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val iconSize = dp(26)
            layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
        }
        return FrameLayout(context).apply {
            background = createOvalBackground(backgroundColor)
            elevation = dp(6).toFloat()
            this.contentDescription = contentDescription
            isClickable = true
            isFocusable = false
            addView(icon)
        }
    }

    private fun createRunningStopView(config: ClickerConfig): Pair<LinearLayout, FrameLayout> {
        val fab = createCircularFab(
            backgroundColor = Color.parseColor("#E53935"),
            iconRes = R.drawable.ic_fab_stop,
            contentDescription = "停止執行"
        ).apply {
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(fabSizePx, fabSizePx).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }

        val countBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(runningPillColor(config, lastAimStatus))
        }
        runningCountBg = countBg
        val countLabel = TextView(context).apply {
            text = formatRunningLabel(config, 0)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            background = countBg
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(2), dp(8), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        runningCountView = countLabel

        val minusBtn = createTunePillButton(text = "-10", deltaMs = -10L)
        val plusBtn = createTunePillButton(text = "+10", deltaMs = 10L)
        val tuneRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = if (isPerfectTimingActive(config)) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                gravity = Gravity.CENTER_HORIZONTAL
            }
            addView(minusBtn)
            addView(
                plusBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(4)
                }
            )
        }
        runningTuneRow = tuneRow

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = false
            isFocusable = false
            addView(fab)
            addView(countLabel)
            addView(tuneRow)
        }
        return Pair(container, fab)
    }

    private fun createTunePillButton(text: String, deltaMs: Long): TextView {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor("#E6263238"))
            setStroke(dp(1), Color.parseColor("#66FFFFFF"))
        }
        return TextView(context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            paint.isFakeBoldText = true
            background = bg
            gravity = Gravity.CENTER
            minWidth = dp(34)
            minHeight = dp(24)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            isClickable = true
            isFocusable = false
            setOnClickListener { onAdjustPerfectMs(deltaMs) }
        }
    }

    private fun createPositioningBar(
        config: ClickerConfig,
        onToggleMode: () -> Unit,
        onConfirm: () -> Unit,
        onCancel: () -> Unit
    ): LinearLayout {
        val containerBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(28).toFloat()
            setColor(Color.parseColor("#E6FFFFFF"))
            setStroke(dp(1), Color.parseColor("#33000000"))
        }

        val modeBtn = createPillButton(
            text = modeToggleLabel(config),
            backgroundColor = modeAccentColor(config.actionType),
            onClick = onToggleMode,
            minWidthDp = 64,
            horizontalPaddingDp = 12,
            textSizeSp = 13f
        )
        modeToggleBtnView = modeBtn

        val confirmBtn = createPillButton(
            text = "確定",
            backgroundColor = Color.parseColor("#2E7D32"),
            onClick = onConfirm,
            minWidthDp = 64,
            horizontalPaddingDp = 16,
            textSizeSp = 14f
        )
        val cancelBtn = createPillButton(
            text = "取消",
            backgroundColor = Color.parseColor("#616161"),
            onClick = onCancel,
            minWidthDp = 60,
            horizontalPaddingDp = 14,
            textSizeSp = 14f
        )

        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = containerBg
            elevation = dp(8).toFloat()
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(modeBtn)
            addView(
                confirmBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(8)
                }
            )
            addView(
                cancelBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(8)
                }
            )
        }
    }

    private fun createPillButton(
        text: String,
        backgroundColor: Int,
        onClick: () -> Unit,
        minWidthDp: Int = 78,
        horizontalPaddingDp: Int = 18,
        textSizeSp: Float = 15f
    ): TextView {
        return TextView(context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            background = createPillBackground(backgroundColor)
            minWidth = dp(minWidthDp)
            minHeight = dp(38)
            setPadding(dp(horizontalPaddingDp), dp(7), dp(horizontalPaddingDp), dp(7))
            isClickable = true
            isFocusable = false
            setOnClickListener { onClick() }
        }
    }

    private fun createOvalBackground(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    private fun createPillBackground(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
            setColor(color)
        }
    }

    private fun modeAccentColor(actionType: ActionType): Int {
        return when (actionType) {
            ActionType.TAP -> Color.parseColor("#1E88E5")
            ActionType.MONSTER_STRIKE_SWIPE -> Color.parseColor("#FB8C00")
        }
    }

    private fun modeToggleLabel(config: ClickerConfig): String {
        return when {
            config.actionType == ActionType.TAP -> "連點"
            config.autoAimTeammateEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> "彈珠瞄準"
            else -> "彈珠亂拉"
        }
    }

    private fun isPerfectTimingActive(config: ClickerConfig): Boolean {
        return config.actionType == ActionType.MONSTER_STRIKE_SWIPE && config.perfectGaugeEnabled
    }

    private fun formatRunningLabel(config: ClickerConfig, count: Int): String {
        return ClickerSettings.formatRunningOverlayLabel(
            config = config,
            count = count,
            aimStatus = lastAimStatus,
            autoAimSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        )
    }

    private fun runningPillColor(config: ClickerConfig, status: AimStatus): Int {
        val autoAimActive = config.actionType == ActionType.MONSTER_STRIKE_SWIPE &&
            config.autoAimTeammateEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        return if (autoAimActive) {
            when (status) {
                AimStatus.AIM_HIT -> Color.parseColor("#E61B5E20")
                AimStatus.AIM_NO_MATCH, AimStatus.RATE_LIMITED -> Color.parseColor("#E6E65100")
                AimStatus.PERMISSION_DENIED, AimStatus.SCREENSHOT_ERROR -> Color.parseColor("#E6B71C1C")
                AimStatus.NONE -> Color.parseColor("#D9212121")
            }
        } else {
            Color.parseColor("#D9212121")
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragAndTapListener(
        view: View,
        params: WindowManager.LayoutParams,
        onPositionChanged: ((x: Int, y: Int) -> Unit)?,
        onTap: (() -> Unit)?,
        onLongPress: (() -> Unit)? = null,
        windowRootView: View = view
    ) {
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var isDragging = false
        var isLongPressTriggered = false

        val longPressRunnable = Runnable {
            if (!isDragging && onLongPress != null) {
                isLongPressTriggered = true
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLongPress.invoke()
            }
        }

        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit

            override fun onViewDetachedFromWindow(v: View) {
                mainHandler.removeCallbacks(longPressRunnable)
            }
        })

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    isDragging = false
                    isLongPressTriggered = false
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (onLongPress != null) {
                        mainHandler.postDelayed(longPressRunnable, longPressTimeoutMs)
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (isLongPressTriggered) {
                        return@setOnTouchListener true
                    }
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!isDragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                        isDragging = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (isDragging) {
                        val (screenW, screenH) = getScreenSize()
                        val viewW = if (windowRootView.width > 0) windowRootView.width else fabSizePx
                        val viewH = if (windowRootView.height > 0) windowRootView.height else fabSizePx
                        val clamped = ClickerGeometry.clampTopLeft(
                            x = (startX + dx).roundToInt(),
                            y = (startY + dy).roundToInt(),
                            viewW = viewW,
                            viewH = viewH,
                            screenW = screenW,
                            screenH = screenH
                        )
                        params.x = clamped.x
                        params.y = clamped.y
                        safeUpdateViewLayout(windowRootView, params)
                        onPositionChanged?.invoke(clamped.x, clamped.y)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (!isDragging && !isLongPressTriggered) {
                        v.performClick()
                        onTap?.invoke()
                    }
                    isDragging = false
                    isLongPressTriggered = false
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    isDragging = false
                    isLongPressTriggered = false
                    true
                }

                else -> false
            }
        }
    }

    private fun createFlags(touchable: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun createOverlayParams(
        width: Int,
        height: Int,
        x: Int,
        y: Int,
        touchable: Boolean
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            createFlags(touchable),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun getScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            Pair(bounds.width().coerceAtLeast(1), bounds.height().coerceAtLeast(1))
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Pair(metrics.widthPixels.coerceAtLeast(1), metrics.heightPixels.coerceAtLeast(1))
        }
    }

    private fun safeAddView(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
            // Ignore window manager errors during teardown or transient states
        }
    }

    private fun safeUpdateViewLayout(view: View, params: WindowManager.LayoutParams) {
        try {
            if (view.isAttachedToWindow) {
                windowManager.updateViewLayout(view, params)
            }
        } catch (_: Exception) {
            // Ignore window manager errors if view detached concurrently
        }
    }

    private fun removeControlView() {
        controlView?.let { safeRemoveView(it) }
        controlView = null
        controlParams = null
        idleFabView = null
        modeToggleBtnView = null
        runningCountView = null
        runningCountBg = null
        runningTuneRow = null
    }

    private fun removeTargetBox() {
        targetBoxView?.let { safeRemoveView(it) }
        targetBoxView = null
        targetParams = null
    }

    private fun safeRemoveView(view: View) {
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
            // Ignore if already removed
        }
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}
