package com.parker.autolock.nativecore

import com.parker.autolock.UsageStore
import android.content.Context

/**
 * Small policy boundary between the Android app and the native policy engine.
 * Android state remains owned by Kotlin; native code receives plain numeric values.
 */
object NativePolicy {
    fun isAppLocked(context: Context, packageName: String): Boolean {
        if (UsageStore.isManuallyLocked(context, packageName)) return true

        val limitMillis = UsageStore.appDailyLimitMinutes(context, packageName)
            .toLong() * 60_000L
        val usedMillis = UsageStore.appUsedMillis(context, packageName)

        return try {
            NativePolicyBridge.isLocked(limitMillis, usedMillis)
        } catch (_: LinkageError) {
            // Safe fallback if a device cannot load the optional native library.
            limitMillis <= 0L || usedMillis >= limitMillis
        }
    }
}
