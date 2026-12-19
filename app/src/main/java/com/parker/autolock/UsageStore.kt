package com.parker.autolock

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.parker.autolock.nativecore.NativePolicy

/**
 * Local-only per-app allowance and shared QR-key storage.
 * The QR secret itself is never persisted; only its SHA-256 hash is stored.
 */
object UsageStore {
    private const val PREFS = "autolock_settings"
    private const val KEY_LIMIT = "daily_limit_minutes"
    private const val KEY_USED = "used_millis"
    private const val KEY_DAY = "usage_day"
    private const val KEY_SECRET_HASH = "qr_secret_hash"
    private const val KEY_PROTECTED_APPS = "protected_apps"
    private const val QR_PREFIX = "AUTOLOCK-KEY:"
    private const val DEFAULT_LIMIT = 120

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun usedKey(packageName: String) = "used_$packageName"
    private fun limitKey(packageName: String) = "limit_$packageName"
    private fun manualLockKey(packageName: String) = "manual_lock_$packageName"

    @Synchronized
    private fun ensureToday(context: Context) {
        val p = prefs(context)
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        if (p.getString(KEY_DAY, "") != today) {
            val editor = p.edit().putString(KEY_DAY, today).putLong(KEY_USED, 0L)
            p.all.keys.filter { it.startsWith("used_") }.forEach { editor.remove(it) }
            editor.apply()
        }
    }

    fun protectedApps(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_PROTECTED_APPS, emptySet())?.toSet() ?: emptySet()

    fun setProtectedApps(context: Context, packages: Set<String>) {
        prefs(context).edit().putStringSet(KEY_PROTECTED_APPS, packages.toSet()).apply()
    }

    fun addProtectedApp(context: Context, packageName: String) {
        setProtectedApps(context, protectedApps(context) + packageName)
    }

    fun removeProtectedApp(context: Context, packageName: String) {
        setProtectedApps(context, protectedApps(context) - packageName)
    }

    fun dailyLimitMinutes(context: Context): Int =
        prefs(context).getInt(KEY_LIMIT, DEFAULT_LIMIT).coerceIn(15, 480)

    fun setDailyLimitMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_LIMIT, minutes.coerceIn(15, 480)).apply()
    }

    fun appDailyLimitMinutes(context: Context, packageName: String): Int {
        val p = prefs(context)
        val fallback = if (packageName == "com.whatsapp") dailyLimitMinutes(context) else DEFAULT_LIMIT
        return p.getInt(limitKey(packageName), fallback).coerceIn(1, 480)
    }

    fun setAppDailyLimitMinutes(context: Context, packageName: String, minutes: Int) {
        prefs(context).edit().putInt(limitKey(packageName), minutes.coerceIn(1, 480)).apply()
    }

    @Synchronized
    fun addAppUsage(context: Context, packageName: String, millis: Long) {
        ensureToday(context)
        val p = prefs(context)
        val current = p.getLong(usedKey(packageName), if (packageName == "com.whatsapp") p.getLong(KEY_USED, 0L) else 0L)
        p.edit().putLong(usedKey(packageName), current + millis.coerceAtLeast(0L)).apply()
    }

    @Synchronized
    fun appUsedMillis(context: Context, packageName: String): Long {
        ensureToday(context)
        val p = prefs(context)
        return p.getLong(usedKey(packageName), if (packageName == "com.whatsapp") p.getLong(KEY_USED, 0L) else 0L)
    }

    @Synchronized
    fun appRemainingMillis(context: Context, packageName: String): Long {
        val allowed = appDailyLimitMinutes(context, packageName).toLong() * 60_000L
        return (allowed - appUsedMillis(context, packageName)).coerceAtLeast(0L)
    }

    fun isManuallyLocked(context: Context, packageName: String): Boolean =
        prefs(context).getBoolean(manualLockKey(packageName), false)

    fun setManuallyLocked(context: Context, packageName: String, locked: Boolean) {
        prefs(context).edit().putBoolean(manualLockKey(packageName), locked).apply()
    }

    fun isAppLocked(context: Context, packageName: String): Boolean =
        NativePolicy.isAppLocked(context, packageName)

    @Synchronized
    fun createNewQrKey(context: Context): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val secret = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(secret.toByteArray(Charsets.UTF_8))
        prefs(context).edit()
            .putString(KEY_SECRET_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
        return QR_PREFIX + secret
    }

    @Synchronized
    fun redeemQrKey(context: Context, scannedValue: String?): Boolean {
        if (scannedValue == null || !scannedValue.startsWith(QR_PREFIX)) return false
        val secret = scannedValue.removePrefix(QR_PREFIX)
        if (secret.isBlank()) return false
        val savedHash = prefs(context).getString(KEY_SECRET_HASH, null) ?: return false
        val candidateHash = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(secret.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP
        )
        if (!MessageDigest.isEqual(
                savedHash.toByteArray(Charsets.UTF_8),
                candidateHash.toByteArray(Charsets.UTF_8)
            )
        ) return false

        ensureToday(context)
        val p = prefs(context)
        val editor = p.edit().putLong(KEY_USED, 0L)
        p.all.keys.filter { it.startsWith("used_") || it.startsWith("manual_lock_") }
            .forEach { editor.remove(it) }
        editor.apply()
        return true
    }

    fun hasQrKey(context: Context): Boolean =
        prefs(context).contains(KEY_SECRET_HASH)

    fun formatDuration(millis: Long): String {
        val totalSeconds = (millis.coerceAtLeast(0L) + 999L) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L -> "${hours}h ${minutes}m"
            minutes > 0L -> "${minutes}m ${seconds}s"
            else -> "${seconds}s"
        }
    }
}
