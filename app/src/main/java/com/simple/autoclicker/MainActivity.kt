package com.simple.autoclicker

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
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
import com.google.android.material.card.MaterialCardView

class MainActivity : AppCompatActivity() {

    private lateinit var tvServiceStatus: TextView
    private lateinit var tvClickerMode: TextView
    private lateinit var btnOpenAccessibility: MaterialButton
    private lateinit var btnOpenAppInfo: MaterialButton
    private lateinit var tvAndroid13Hint: TextView
    private lateinit var btnToggleOverlay: MaterialButton
    private lateinit var btnStopClicking: MaterialButton
    private lateinit var cardTestArea: MaterialCardView
    private lateinit var tvTestCount: TextView
    private lateinit var btnResetTestCount: MaterialButton

    private var testTapCount = 0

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
        tvAndroid13Hint = findViewById(R.id.tvAndroid13Hint)
        btnToggleOverlay = findViewById(R.id.btnToggleOverlay)
        btnStopClicking = findViewById(R.id.btnStopClicking)
        cardTestArea = findViewById(R.id.cardTestArea)
        tvTestCount = findViewById(R.id.tvTestCount)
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

        cardTestArea.setOnClickListener {
            testTapCount += 1
            updateTestCountText()
        }

        btnResetTestCount.setOnClickListener {
            testTapCount = 0
            updateTestCountText()
        }

        updateTestCountText()
    }

    override fun onResume() {
        super.onResume()
        AutoClickerAccessibilityService.stateListener = {
            if (!isFinishing && !isDestroyed) {
                updateUi()
            }
        }
        updateUi()
    }

    override fun onPause() {
        AutoClickerAccessibilityService.stateListener = null
        super.onPause()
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

            btnToggleOverlay.visibility = View.VISIBLE
            btnToggleOverlay.setText(if (visible) R.string.btn_hide_fab else R.string.btn_show_fab)

            if (!visible) {
                tvClickerMode.setText(R.string.status_overlay_hidden)
                btnStopClicking.visibility = View.GONE
            } else {
                when (mode) {
                    ClickerMode.IDLE -> {
                        tvClickerMode.setText(R.string.status_mode_idle)
                        btnStopClicking.visibility = View.GONE
                    }

                    ClickerMode.POSITIONING -> {
                        tvClickerMode.setText(R.string.status_mode_positioning)
                        btnStopClicking.visibility = View.GONE
                    }

                    ClickerMode.RUNNING -> {
                        tvClickerMode.text = getString(R.string.status_mode_running, count)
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
        tvTestCount.text = getString(R.string.test_area_count, testTapCount)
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
}
