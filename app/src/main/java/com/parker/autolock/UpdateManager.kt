package com.parker.autolock

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.getSystemService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionName: String,
    val versionCode: Long,
    val notes: String,
    val apkUrl: String
)

data class UpdateDownloadProgress(
    val percent: Int,
    val complete: Boolean,
    val failed: Boolean
)

object UpdateManager {
    private const val RELEASES_API =
        "https://api.github.com/repos/ParkerJnr/AutoLock/releases/latest"

    suspend fun checkForUpdate(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val connection = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "AutoLock-Android")
        }
        try {
            if (connection.responseCode !in 200..299) return@withContext null
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name")
            val versionCode = tag.substringAfterLast('.').toLongOrNull() ?: return@withContext null
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val installedCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            if (versionCode <= installedCode) return@withContext null

            val assets = json.optJSONArray("assets") ?: return@withContext null
            var apkUrl: String? = null
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                if (asset.optString("name") == "AutoLock.apk") {
                    apkUrl = asset.optString("browser_download_url")
                    break
                }
            }
            val url = apkUrl?.takeIf { it.startsWith("https://") } ?: return@withContext null
            UpdateInfo(
                versionName = tag.removePrefix("v"),
                versionCode = versionCode,
                notes = json.optString("body").ifBlank { "Performance improvements and bug fixes." },
                apkUrl = url
            )
        } finally {
            connection.disconnect()
        }
    }

    fun download(context: Context, update: UpdateInfo): Long {
        val manager = context.getSystemService<DownloadManager>()
            ?: error("Android download service is unavailable.")
        val request = DownloadManager.Request(Uri.parse(update.apkUrl)).apply {
            setTitle("AutoLock ${update.versionName}")
            setDescription("Downloading AutoLock update")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                "AutoLock-update.apk"
            )
            setAllowedOverMetered(true)
            setAllowedOverRoaming(false)
        }
        return manager.enqueue(request)
    }

    fun progress(context: Context, downloadId: Long): UpdateDownloadProgress {
        val manager = context.getSystemService<DownloadManager>()
            ?: return UpdateDownloadProgress(0, false, true)
        val cursor = manager.query(DownloadManager.Query().setFilterById(downloadId))
        cursor?.use {
            if (!it.moveToFirst()) return UpdateDownloadProgress(0, false, true)
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val percent = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> UpdateDownloadProgress(100, true, false)
                DownloadManager.STATUS_FAILED -> UpdateDownloadProgress(percent, false, true)
                else -> UpdateDownloadProgress(percent, false, false)
            }
        }
        return UpdateDownloadProgress(0, false, true)
    }

    fun install(context: android.app.Activity, downloadId: Long): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                )
            )
            return false
        }
        val manager = context.getSystemService<DownloadManager>() ?: return false
        val apkUri = manager.getUriForDownloadedFile(downloadId) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        return true
    }
}
