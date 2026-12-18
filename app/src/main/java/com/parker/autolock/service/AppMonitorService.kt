package com.parker.autolock.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.util.Log

/**
 * Phase 1 monitor: confirms when WhatsApp becomes the foreground app.
 *
 * This service deliberately does not read screen contents, click controls,
 * or block the user yet. Enforcement will be added in a later phase using
 * an explicit, visible accessibility overlay and a user-controlled QR flow.
 */
class AppMonitorService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val packageName = event.packageName?.toString() ?: return
        if (packageName == TARGET_PACKAGE) {
            Log.i(TAG, "WhatsApp opened; AutoLock monitor received foreground event.")
        }
    }

    override fun onInterrupt() {
        Log.i(TAG, "Accessibility monitoring interrupted.")
    }

    companion object {
        private const val TAG = "AutoLockMonitor"
        private const val TARGET_PACKAGE = "com.whatsapp"
    }
}
