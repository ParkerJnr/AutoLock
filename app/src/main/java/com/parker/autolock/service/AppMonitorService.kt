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
 * Watches foreground app changes and counts time only while WhatsApp is foreground.
 * When the allowance is exhausted, a visible accessibility overlay covers WhatsApp
 * and provides a route back to AutoLock for QR-key redemption.
 *
 * This service does not inspect screen contents or interact with WhatsApp controls.
 */
class AppMonitorService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var whatsappForeground = false
    private var lockView: View? = null
    private lateinit var windowManager: WindowManager

    private val usageTicker = object : Runnable {
        override fun run() {
            if (!whatsappForeground) return
            UsageStore.addUsage(this@AppMonitorService, 1_000L)
            refreshLockOverlay()
            handler.postDelayed(this, 1_000L)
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

        // Accessibility overlays can generate their own window-state events.
        // Treating AutoLock's overlay as an app switch would clear the foreground
        // flag, remove the overlay, and cause it to flash repeatedly over WhatsApp.
        if (packageName == this.packageName) return

        val nowWhatsApp = packageName == TARGET_PACKAGE

        if (nowWhatsApp && !whatsappForeground) {
            whatsappForeground = true
            handler.removeCallbacks(usageTicker)
            handler.post(usageTicker)
        } else if (!nowWhatsApp && whatsappForeground) {
            whatsappForeground = false
            handler.removeCallbacks(usageTicker)
        }

        refreshLockOverlay()
    }

    private fun refreshLockOverlay() {
        if (!::windowManager.isInitialized) return
        if (whatsappForeground && UsageStore.isLocked(this)) {
            showLockOverlay()
        } else {
            removeLockOverlay()
        }
    }

    private fun showLockOverlay() {
        if (lockView != null) return

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(52, 52, 52, 52)
            background = GradientDrawable().apply {
                setColor(Color.rgb(9, 11, 9))
            }
            isClickable = true
            isFocusable = true
        }

        val title = TextView(this).apply {
            text = "Time is up"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val message = TextView(this).apply {
            text = "Your WhatsApp allowance has been used for today. Open AutoLock and scan your printed QR key to reset the allowance."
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
        ).apply {
            gravity = Gravity.CENTER
        }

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
        whatsappForeground = false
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
        private const val TARGET_PACKAGE = "com.whatsapp"
        @Volatile private var activeService: AppMonitorService? = null

        fun refreshActiveOverlay() {
            activeService?.refreshLockOverlay()
        }
    }
}
