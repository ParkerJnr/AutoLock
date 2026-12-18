package com.parker.autolock.service

import android.accessibilityservice.AccessibilityService
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.parker.autolock.MainActivity
import com.parker.autolock.UsageStore
import com.parker.autolock.data.AnalyticsStore

/**
 * Counts actual foreground time using Android usage events when the user grants
 * Usage Access. Accessibility window events remain the fallback. Screen content
 * is never inspected.
 */
class AppMonitorService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var monitorThread: HandlerThread? = null
    private lateinit var monitorHandler: Handler
    @Volatile private var activePackage: String? = null
    private var lastOverlayPackage: String? = null
    private var lastOverlayLocked: Boolean? = null
    private var lockView: View? = null
    // Prevent the foreground-app poller from recreating the overlay while the dashboard opens.
    @Volatile private var openingDashboard = false
    private lateinit var windowManager: WindowManager
    private lateinit var usageStatsManager: UsageStatsManager
    @Volatile private var usageAccessGranted = false
    private var lastUsageQueryWallTime = 0L
    private var lastAccountedUptime = 0L
    private var pendingAnalyticsPackage: String? = null
    private var pendingAnalyticsMillis = 0L
    private var lastLoggedLockPackage: String? = null
    private val analytics by lazy { AnalyticsStore.getInstance(this) }

    private val usageTicker = object : Runnable {
        override fun run() {
            if (!::usageStatsManager.isInitialized) return

            val nowUptime = SystemClock.uptimeMillis()
            val nowWall = System.currentTimeMillis()

            val accessNow = hasUsageAccess()
            if (accessNow != usageAccessGranted) {
                accountCurrentUsage(nowUptime)
                usageAccessGranted = accessNow
                activePackage = null
                lastAccountedUptime = nowUptime
                lastUsageQueryWallTime = if (accessNow) nowWall - INITIAL_LOOKBACK_MS else nowWall
            }

            if (usageAccessGranted) {
                updateForegroundFromUsageEvents(nowWall)
            }

            accountCurrentUsage(nowUptime)
            updateOverlayIfNeeded()
            monitorHandler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        usageStatsManager = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        usageAccessGranted = hasUsageAccess()
        val now = System.currentTimeMillis()
        lastUsageQueryWallTime = if (usageAccessGranted) now - INITIAL_LOOKBACK_MS else now
        lastAccountedUptime = SystemClock.uptimeMillis()
        activeService = this
        monitorThread?.quitSafely()
        monitorThread = HandlerThread("AutoLock-Monitor").also { thread ->
            thread.start()
            monitorHandler = Handler(thread.looper)
        }
        monitorHandler.removeCallbacks(usageTicker)
        monitorHandler.post(usageTicker)
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        return try {
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                packageName
            ) == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    private fun updateForegroundFromUsageEvents(nowWall: Long) {
        val begin = lastUsageQueryWallTime.coerceAtMost(nowWall - 1L)
        if (begin >= nowWall) return
        try {
            val events = usageStatsManager.queryEvents(begin, nowWall)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED,
                    UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                        setActivePackage(event.packageName)
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                        if (activePackage == event.packageName) setActivePackage(null)
                    }
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> setActivePackage(null)
                }
            }
            lastUsageQueryWallTime = nowWall
        } catch (_: Exception) {
            // Keep the last known foreground app; accessibility remains available as fallback.
        }
    }

    private fun accountCurrentUsage(nowUptime: Long) {
        val packageName = activePackage
        val delta = (nowUptime - lastAccountedUptime).coerceAtLeast(0L)
        if (packageName != null && delta > 0L &&
            packageName in UsageStore.protectedApps(this)
        ) {
            UsageStore.addAppUsage(this, packageName, delta)
            if (pendingAnalyticsPackage != null && pendingAnalyticsPackage != packageName) {
                flushAnalyticsUsage()
            }
            pendingAnalyticsPackage = packageName
            pendingAnalyticsMillis += delta
            if (pendingAnalyticsMillis >= ANALYTICS_FLUSH_INTERVAL_MS) {
                flushAnalyticsUsage()
            }
        }
        lastAccountedUptime = nowUptime
    }

    private fun flushAnalyticsUsage() {
        val pkg = pendingAnalyticsPackage
        val duration = pendingAnalyticsMillis
        if (pkg != null && duration > 0L) {
            analytics.recordUsage(pkg, duration, System.currentTimeMillis())
        }
        pendingAnalyticsPackage = null
        pendingAnalyticsMillis = 0L
    }

    private fun setActivePackage(nextPackage: String?) {
        if (nextPackage == packageName) {
            openingDashboard = true
        } else if (nextPackage != null) {
            openingDashboard = false
        }

        val normalized = nextPackage
            ?.takeIf { it != packageName }
            ?.takeIf { it in UsageStore.protectedApps(this) }

        if (normalized != activePackage) {
            accountCurrentUsage(SystemClock.uptimeMillis())
            flushAnalyticsUsage()
            activePackage = normalized
            lastLoggedLockPackage = null
            updateOverlayIfNeeded()
        }
    }

    private fun updateOverlayIfNeeded() {
        val packageName = activePackage
        val locked = packageName != null && UsageStore.isAppLocked(this, packageName)
        if (packageName != lastOverlayPackage || locked != lastOverlayLocked) {
            lastOverlayPackage = packageName
            lastOverlayLocked = locked
            handler.post { refreshLockOverlay() }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return

        // Keep package/usage processing off the main thread. Accessibility
        // callbacks arrive on the UI thread, so hand the small event to the monitor.
        monitorHandler.post {
            // Usage Access remains the primary tracker, with accessibility as fallback.
            if (usageAccessGranted) {
                if (packageName in UsageStore.protectedApps(this)) {
                    setActivePackage(packageName)
                }
                return@post
            }

            if (packageName == this.packageName) {
                if (activePackage == null) {
                    openingDashboard = true
                    handler.post { removeLockOverlay() }
                }
                return@post
            }

            setActivePackage(packageName)
        }
    }

    private fun refreshLockOverlay() {
        if (!::windowManager.isInitialized) return
        if (openingDashboard) {
            removeLockOverlay()
            return
        }
        val packageName = activePackage
        if (packageName != null && UsageStore.isAppLocked(this, packageName)) {
            if (lastLoggedLockPackage != packageName) {
                val manual = UsageStore.isManuallyLocked(this, packageName)
                if (!manual) {
                    analytics.recordEvent(
                        eventType = "AUTO_LOCK",
                        packageName = packageName,
                        reason = "Daily usage limit reached"
                    )
                }
                lastLoggedLockPackage = packageName
            }
            showLockOverlay(packageName)
        } else {
            lastLoggedLockPackage = null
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
            // Keep the lock surface touchable without taking keyboard/system-navigation focus.
            isFocusable = false
        }

        val title = TextView(this).apply {
            text = "App locked"
            textSize = 29f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val message = TextView(this).apply {
            text = "$appName has reached its daily limit or was locked manually. Scan your universal AutoLock QR key to unlock all protected apps."
            textSize = 17f
            setTextColor(Color.rgb(224, 232, 224))
            gravity = Gravity.CENTER
            setLineSpacing(5f, 1.0f)
            setPadding(0, 22, 0, 28)
        }
        val openButton = Button(this).apply {
            text = "Open AutoLock"
            setOnClickListener {
                // Set this before changing activePackage: that change refreshes the overlay.
                // Keeping the guard active prevents the 1-second ticker from covering the dashboard.
                if (openingDashboard) return@setOnClickListener
                openingDashboard = true
                isEnabled = false
                removeLockOverlay()
                monitorHandler.post { setActivePackage(null) }
                val intent = Intent(this@AppMonitorService, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    openingDashboard = false
                    isEnabled = true
                    handler.post { refreshLockOverlay() }
                }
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
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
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
        if (::monitorHandler.isInitialized) {
            monitorHandler.removeCallbacks(usageTicker)
            monitorHandler.post {
                accountCurrentUsage(SystemClock.uptimeMillis())
                flushAnalyticsUsage()
                activePackage = null
                updateOverlayIfNeeded()
            }
        }
        openingDashboard = false
        handler.post { removeLockOverlay() }
    }

    override fun onDestroy() {
        if (::monitorHandler.isInitialized) {
            monitorHandler.removeCallbacks(usageTicker)
            accountCurrentUsage(SystemClock.uptimeMillis())
            flushAnalyticsUsage()
        }
        monitorThread?.quitSafely()
        monitorThread = null
        handler.post { removeLockOverlay() }
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 1_000L
        private const val ANALYTICS_FLUSH_INTERVAL_MS = 15_000L
        private const val INITIAL_LOOKBACK_MS = 24L * 60L * 60L * 1_000L
        @Volatile private var activeService: AppMonitorService? = null

        fun refreshActiveOverlay() {
            activeService?.let { service ->
                service.handler.post { service.refreshLockOverlay() }
            }
        }
    }
}
