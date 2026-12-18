package com.parker.autolock.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.parker.autolock.MainActivity
import com.parker.autolock.UsageStore

/**
 * Watches foreground protected apps, counts their individual usage, and covers
 * an app with a visible lock overlay when its allowance is exhausted.
 * It does not inspect screen contents or interact with other apps.
 */
class AppMonitorService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var activePackage: String? = null
    private var lockView: View? = null
    private lateinit var windowManager: WindowManager

    private val usageTicker = object : Runnable {
        override fun run() {
            val packageName = activePackage ?: return
            if (packageName in UsageStore.protectedApps(this@AppMonitorService)) {
                UsageStore.addAppUsage(this@AppMonitorService, packageName, 1_000L)
                refreshLockOverlay()
                handler.postDelayed(this, 1_000L)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        activeService = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return

        // Ignore our own overlay/activity events so the lock screen cannot toggle itself.
        if (packageName == this.packageName) return

        val protected = UsageStore.protectedApps(this)
        val nextPackage = packageName.takeIf { it in protected }
        if (nextPackage != activePackage) {
            activePackage = nextPackage
            handler.removeCallbacks(usageTicker)
            if (activePackage != null) handler.post(usageTicker)
        }
        refreshLockOverlay()
    }

    private fun refreshLockOverlay() {
        if (!::windowManager.isInitialized) return
        val packageName = activePackage
        if (packageName != null && UsageStore.isAppLocked(this, packageName)) {
            showLockOverlay(packageName)
        } else {
            removeLockOverlay()
        }
    }

    private fun showLockOverlay(packageName: String) {
        if (lockView != null) return

        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (_: Exception) {
            "This app"
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(52, 52, 52, 52)
            background = GradientDrawable().apply { setColor(Color.rgb(9, 11, 9)) }
            isClickable = true
            isFocusable = true
        }

        val title = TextView(this).apply {
            text = "App locked"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val message = TextView(this).apply {
            text = "$appName has reached its daily limit or was locked manually. Scan your universal AutoLock QR key to unlock all protected apps."
            textSize = 16f
            setTextColor(Color.rgb(190, 198, 188))
            gravity = Gravity.CENTER
            setPadding(0, 22, 0, 28)
        }
        val openButton = Button(this).apply {
            text = "Open AutoLock"
            setOnClickListener {
                val intent = Intent(this@AppMonitorService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(intent)
            }
        }

        panel.addView(title, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        panel.addView(message, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        panel.addView(openButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }

        try {
            windowManager.addView(panel, params)
            lockView = panel
        } catch (_: Exception) {
            lockView = null
        }
    }

    private fun removeLockOverlay() {
        val view = lockView ?: return
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        }
        lockView = null
    }

    override fun onInterrupt() {
        activePackage = null
        handler.removeCallbacks(usageTicker)
        removeLockOverlay()
    }

    override fun onDestroy() {
        handler.removeCallbacks(usageTicker)
        removeLockOverlay()
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var activeService: AppMonitorService? = null

        fun refreshActiveOverlay() {
            activeService?.refreshLockOverlay()
        }
    }
}
