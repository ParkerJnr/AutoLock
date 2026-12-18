package com.parker.autolock

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.provider.Settings
import android.os.Process
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.print.PrintHelper
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.parker.autolock.service.AppMonitorService
import com.parker.autolock.data.AnalyticsStore
import kotlinx.coroutines.delay

private data class InstalledApp(val packageName: String, val label: String)

class MainActivity : ComponentActivity() {
    private val qrScanner = registerForActivityResult(ScanContract()) { result ->
        if (UsageStore.redeemQrKey(this, result.contents)) {
            AnalyticsStore.getInstance(this).recordEvent(
                eventType = "QR_UNLOCK",
                reason = "Universal QR key accepted; protected-app timers reset"
            )
            AppMonitorService.refreshActiveOverlay()
            Toast.makeText(this, "All protected apps unlocked. Daily timers reset.", Toast.LENGTH_LONG).show()
        } else if (result.contents != null) {
            Toast.makeText(this, "That QR key is not valid for this AutoLock installation.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AutoLockTheme {
                var protectedPackages by remember { mutableStateOf(UsageStore.protectedApps(this)) }
                var monitoring by remember { mutableStateOf(isMonitoringEnabled()) }
                var previousMonitoring by remember { mutableStateOf<Boolean?>(null) }
                var usageAccess by remember { mutableStateOf(isUsageAccessEnabled()) }
                var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
                var message by remember { mutableStateOf("") }
                var pickerOpen by remember { mutableStateOf(false) }
                var refresh by remember { mutableIntStateOf(0) }
                var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
                var updateCheckMessage by remember { mutableStateOf("Checking for updates…") }
                var updateDownloadId by remember { mutableStateOf<Long?>(null) }
                var updateProgress by remember { mutableIntStateOf(0) }
                var updateDownloadComplete by remember { mutableStateOf(false) }
                var updateDownloadFailed by remember { mutableStateOf(false) }
                val apps = remember { loadLaunchableApps() }
                val owner = LocalLifecycleOwner.current

                DisposableEffect(owner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            val currentMonitoring = isMonitoringEnabled()
                            if (previousMonitoring != null && previousMonitoring != currentMonitoring) {
                                AnalyticsStore.getInstance(this@MainActivity).recordEvent(
                                    eventType = "MONITORING_CHANGED",
                                    reason = if (currentMonitoring) "Accessibility monitoring enabled" else "Accessibility monitoring disabled"
                                )
                            }
                            previousMonitoring = currentMonitoring
                            monitoring = currentMonitoring
                            usageAccess = isUsageAccessEnabled()
                            protectedPackages = UsageStore.protectedApps(this@MainActivity)
                            refresh++
                        }
                    }
                    owner.lifecycle.addObserver(observer)
                    onDispose { owner.lifecycle.removeObserver(observer) }
                }
                LaunchedEffect(owner) {
                    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        while (true) {
                            try {
                                val found = UpdateManager.checkForUpdate(this@MainActivity)
                                availableUpdate = found
                                updateCheckMessage = if (found == null) "You're using the latest version." else "A new version is ready."
                            } catch (_: Exception) {
                                updateCheckMessage = "Couldn't check for updates. We'll try again."
                            }
                            delay(180_000L)
                        }
                    }
                }
                LaunchedEffect(updateDownloadId) {
                    val id = updateDownloadId ?: return@LaunchedEffect
                    while (true) {
                        val progress = UpdateManager.progress(this@MainActivity, id)
                        updateProgress = progress.percent
                        updateDownloadComplete = progress.complete
                        updateDownloadFailed = progress.failed
                        if (progress.complete || progress.failed) break
                        delay(600L)
                    }
                }
                LaunchedEffect(Unit) {
                    while (true) {
                        delay(5_000L)
                        refresh++
                    }
                }

                AutoLockThemeContent(
                    apps = apps,
                    protectedPackages = protectedPackages,
                    monitoring = monitoring,
                    usageAccess = usageAccess,
                    hasQr = UsageStore.hasQrKey(this),
                    qrBitmap = qrBitmap,
                    message = message,
                    refresh = refresh,
                    updateInfo = availableUpdate,
                    updateCheckMessage = updateCheckMessage,
                    updateProgress = updateProgress,
                    updateDownloading = updateDownloadId != null && !updateDownloadComplete && !updateDownloadFailed,
                    updateDownloadComplete = updateDownloadComplete,
                    updateDownloadFailed = updateDownloadFailed,
                    onDownloadUpdate = {
                        availableUpdate?.let {
                            updateDownloadId = UpdateManager.download(this@MainActivity, it)
                            updateProgress = 0
                            updateDownloadComplete = false
                            updateDownloadFailed = false
                        }
                    },
                    onInstallUpdate = {
                        updateDownloadId?.let { UpdateManager.install(this@MainActivity, it) }
                    },
                    onPickApps = { pickerOpen = true },
                    onMonitoring = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onUsageAccess = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                    onCreateQr = {
                        qrBitmap = createQrBitmap(UsageStore.createNewQrKey(this))
                        message = "Universal key created. It unlocks every protected app and replaces the previous key."
                    },
                    onPrintQr = {
                        qrBitmap?.let {
                            PrintHelper(this).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }
                                .printBitmap("AutoLock universal unlock key", it)
                        }
                    },
                    onScanQr = {
                        qrScanner.launch(ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt("Scan your universal AutoLock unlock key")
                            setBeepEnabled(false)
                            setOrientationLocked(false)
                        })
                    },
                    onToggleApp = { app, enabled ->
                        protectedPackages = if (enabled) protectedPackages + app.packageName else protectedPackages - app.packageName
                        UsageStore.setProtectedApps(this, protectedPackages)
                        AppMonitorService.refreshActiveOverlay()
                    },
                    onSaveLimit = { pkg, minutes ->
                        UsageStore.setAppDailyLimitMinutes(this, pkg, minutes)
                        refresh++
                        AppMonitorService.refreshActiveOverlay()
                        message = "Daily limit saved."
                    },
                    onLockNow = { pkg ->
                        UsageStore.setManuallyLocked(this, pkg, true)
                        AnalyticsStore.getInstance(this).recordEvent(
                            eventType = "MANUAL_LOCK",
                            packageName = pkg,
                            reason = "User selected Lock now"
                        )
                        AppMonitorService.refreshActiveOverlay()
                        refresh++
                        message = "App locked. Scan the universal QR key to unlock all protected apps."
                    }
                )

                if (pickerOpen) {
                    AppPickerDialog(
                        apps = apps,
                        selected = protectedPackages,
                        onToggle = { app, enabled ->
                            protectedPackages = if (enabled) protectedPackages + app.packageName else protectedPackages - app.packageName
                            UsageStore.setProtectedApps(this, protectedPackages)
                            AppMonitorService.refreshActiveOverlay()
                        },
                        onDismiss = { pickerOpen = false }
                    )
                }
            }
        }
    }

    private fun isUsageAccessEnabled(): Boolean {
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        return try {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) { false }
    }

    private fun loadLaunchableApps(): List<InstalledApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities: List<ResolveInfo> = packageManager.queryIntentActivities(intent, 0)
        return activities.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == packageName) return@mapNotNull null
            InstalledApp(pkg, info.loadLabel(packageManager).toString())
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    private fun createQrBitmap(payload: String): Bitmap {
        val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, 720, 720)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            pixels[y * w + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun isMonitoringEnabled(): Boolean {
        val expected = ComponentName(this, AppMonitorService::class.java)
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (ComponentName.unflattenFromString(splitter.next()) == expected) return true
        }
        return false
    }
}

@Composable
private fun AutoLockTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFB8F36B),
            background = Color(0xFF090B09),
            surface = Color(0xFF151915),
            onBackground = Color(0xFFF2F4EF),
            onSurface = Color(0xFFF2F4EF)
        ),
        content = content
    )
}

@Composable
private fun AppPickerDialog(
    apps: List<InstalledApp>,
    selected: Set<String>,
    onToggle: (InstalledApp, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose apps to protect") },
        text = {
            if (apps.isEmpty()) Text("No launchable apps were found.")
            else {
                var search by remember { mutableStateOf("") }
                val filteredApps = apps.filter {
                    it.label.contains(search, ignoreCase = true) ||
                        it.packageName.contains(search, ignoreCase = true)
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search installed apps") }
                    )
                    Text("${selected.size} protected · ${apps.size} available",
                        color = Color(0xFFADB5AA), fontSize = 12.sp)
                    LazyColumn(Modifier.height(350.dp)) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = app.packageName in selected, onCheckedChange = { onToggle(app, it) })
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, fontWeight = FontWeight.SemiBold)
                                    Text(app.packageName, color = Color(0xFF899187), fontSize = 10.sp)
                                }
                            }
                        }
                        if (filteredApps.isEmpty()) item {
                            Text("No apps match your search.", color = Color(0xFFADB5AA),
                                modifier = Modifier.padding(16.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun AutoLockThemeContent(
    apps: List<InstalledApp>,
    protectedPackages: Set<String>,
    monitoring: Boolean,
    usageAccess: Boolean,
    hasQr: Boolean,
    qrBitmap: Bitmap?,
    message: String,
    refresh: Int,
    updateInfo: UpdateInfo?,
    updateCheckMessage: String,
    updateProgress: Int,
    updateDownloading: Boolean,
    updateDownloadComplete: Boolean,
    updateDownloadFailed: Boolean,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onPickApps: () -> Unit,
    onMonitoring: () -> Unit,
    onUsageAccess: () -> Unit,
    onCreateQr: () -> Unit,
    onPrintQr: () -> Unit,
    onScanQr: () -> Unit,
    onToggleApp: (InstalledApp, Boolean) -> Unit,
    onSaveLimit: (String, Int) -> Unit,
    onLockNow: (String) -> Unit
) {
    @Suppress("UNUSED_VARIABLE") val refreshTrigger = refresh
    val selectedApps = protectedPackages.map { pkg ->
        apps.firstOrNull { it.packageName == pkg } ?: InstalledApp(pkg, pkg)
    }.sortedBy { it.label.lowercase() }

    var selectedTab by remember { mutableStateOf("Home") }
    val context = LocalContext.current
    var activityItems by remember { mutableStateOf(emptyList<com.parker.autolock.data.ActivityEventEntity>()) }
    var usageSessions by remember { mutableStateOf(emptyList<com.parker.autolock.data.UsageSessionEntity>()) }
    var activityFilter by remember { mutableStateOf("All") }
    var insightsSessions by remember { mutableStateOf(emptyList<com.parker.autolock.data.UsageSessionEntity>()) }
    var insightsEvents by remember { mutableStateOf(emptyList<com.parker.autolock.data.ActivityEventEntity>()) }
    var insightsPeriod by remember { mutableStateOf("Today") }

    LaunchedEffect(selectedTab, refresh) {
        if (selectedTab == "Activity") {
            runCatching {
                val analytics = AnalyticsStore.getInstance(context)
                val loadedEvents = analytics.recentActivity(200)
                val loadedSessions = analytics.recentSessions(200)
                activityItems = loadedEvents
                usageSessions = loadedSessions
            }
        }
    }

    LaunchedEffect(selectedTab, refresh, insightsPeriod) {
        if (selectedTab == "Insights") {
            runCatching {
                val (fromMillis, untilMillis) = insightPeriodBounds(insightsPeriod)
                val analytics = AnalyticsStore.getInstance(context)
                insightsSessions = analytics.sessionsBetween(fromMillis, untilMillis)
                insightsEvents = analytics.activityBetween(fromMillis, untilMillis)
            }
        }
    }

    Scaffold(
        containerColor = Color(0xFF000000),
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF090D0A)) {
                listOf("Home", "Insights", "Activity", "Unlock", "Settings").forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = {
                            val icon = when (tab) {
                                "Home" -> Icons.Outlined.Security
                                "Insights" -> Icons.Outlined.QueryStats
                                "Activity" -> Icons.Outlined.History
                                "Unlock" -> Icons.Outlined.QrCode
                                else -> Icons.Outlined.Settings
                            }
                            Icon(icon, contentDescription = tab)
                        },
                        label = { Text(tab) },
                        alwaysShowLabel = true
                    )
                }
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            "Activity" -> ActivityScreen(
                events = activityItems,
                sessions = usageSessions,
                filter = activityFilter,
                onFilterChange = { activityFilter = it },
                modifier = Modifier.padding(innerPadding)
            )
            "Insights" -> InsightsScreen(
                sessions = insightsSessions,
                events = insightsEvents,
                period = insightsPeriod,
                onPeriodChange = { insightsPeriod = it },
                appLabels = apps.associate { it.packageName to it.label },
                protectedAppCount = protectedPackages.size,
                modifier = Modifier.padding(innerPadding)
            )
            "Unlock" -> UniversalUnlockScreen(
                hasQr = hasQr,
                qrBitmap = qrBitmap,
                message = message,
                onCreateQr = onCreateQr,
                onPrintQr = onPrintQr,
                onScanQr = onScanQr,
                modifier = Modifier.padding(innerPadding)
            )
            "Settings" -> SettingsScreen(
                monitoring = monitoring,
                usageAccess = usageAccess,
                updateMessage = updateCheckMessage,
                updateAvailable = updateInfo != null,
                onOpenMonitoring = onMonitoring,
                onOpenUsageAccess = onUsageAccess,
                modifier = Modifier.padding(innerPadding)
            )
            else -> Surface(Modifier.fillMaxSize().padding(innerPadding), color = Color(0xFF000000)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("AUTOLOCK", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Text("Your time. Your rules.", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                }
                Surface(shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.padding(12.dp)) {
                        Icon(Icons.Outlined.Security, contentDescription = "AutoLock security")
                    }
                }
            }

            UpdateCard(
                updateInfo = updateInfo,
                checkMessage = updateCheckMessage,
                progress = updateProgress,
                downloading = updateDownloading,
                downloadComplete = updateDownloadComplete,
                downloadFailed = updateDownloadFailed,
                onDownload = onDownloadUpdate,
                onInstall = onInstallUpdate
            )

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("PROTECTED APPS", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text("Choose installed apps. Each app has its own daily timer; one QR key unlocks them all.", color = Color(0xFFADB5AA), fontSize = 14.sp, lineHeight = 20.sp)
                    Button(onClick = onPickApps, modifier = Modifier.fillMaxWidth()) { Text("＋  Add or remove apps") }
                    if (selectedApps.isEmpty()) Text("No apps selected yet.", color = Color(0xFFADB5AA))
                    selectedApps.forEach { app ->
                        ProtectedAppCard(
                            app = app,
                            onSave = { onSaveLimit(app.packageName, it) },
                            onLock = { onLockNow(app.packageName) },
                            onRemove = { onToggleApp(app, false) }
                        )
                    }
                    Text(
                        if (monitoring) "Accessibility monitoring is enabled." else "Monitoring is not enabled. Switch on AutoLock in Android Accessibility settings.",
                        color = if (monitoring) MaterialTheme.colorScheme.primary else Color(0xFFADB5AA),
                        fontSize = 13.sp
                    )
                    OutlinedButton(onClick = onMonitoring, modifier = Modifier.fillMaxWidth()) {
                        Text(if (monitoring) "Open accessibility settings" else "Enable AutoLock monitoring")
                    }
                    Text(
                        if (usageAccess) "Precise usage access is enabled. AutoLock can follow foreground app changes more reliably."
                        else "For more reliable counting, grant Usage Access. This helps AutoLock detect app switches and recover when temporary system windows appear.",
                        color = if (usageAccess) MaterialTheme.colorScheme.primary else Color(0xFFADB5AA),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    OutlinedButton(onClick = onUsageAccess, modifier = Modifier.fillMaxWidth()) {
                        Text(if (usageAccess) "Manage Usage Access" else "Grant Usage Access for accurate counting")
                    }
                }
            }

            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            Text("Usage is stored locally. AutoLock does not read messages or send usage data anywhere.", color = Color(0xFF899187), fontSize = 12.sp)
            Text("AutoLock 0.3.0 · Multi-app protection", color = Color(0xFF899187), fontSize = 11.sp)
        }
            }
        }
    }
}


@Composable
private fun UpdateCard(
    updateInfo: UpdateInfo?,
    checkMessage: String,
    progress: Int,
    downloading: Boolean,
    downloadComplete: Boolean,
    downloadFailed: Boolean,
    onDownload: () -> Unit,
    onInstall: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (updateInfo != null) Color(0xFF1D2B1B) else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("SOFTWARE UPDATES", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Text(
                        if (updateInfo != null) "AutoLock ${updateInfo.versionName} is available"
                        else "AutoLock updater",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
            }
            Text(
                if (updateInfo != null) "A newer version is ready. Update to get the latest improvements."
                else checkMessage,
                color = Color(0xFFADB5AA),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            if (updateInfo != null) {
                Text("WHAT'S NEW", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(updateInfo.notes.take(1200), color = Color(0xFFD7DED3), fontSize = 12.sp, lineHeight = 18.sp)
            }
            if (downloading) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
                Text("Downloading update… $progress%", color = Color(0xFFADB5AA), fontSize = 12.sp)
            } else if (downloadComplete) {
                Text("Download complete. The update is ready to install.", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) { Text("Install update") }
                Text("Android will ask you to confirm the installation.", color = Color(0xFFADB5AA), fontSize = 11.sp)
            } else if (downloadFailed) {
                Text("Download failed. Check your connection and try again.", color = Color(0xFFFFB4AB), fontSize = 12.sp)
                Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) { Text("Retry download") }
            } else if (updateInfo != null) {
                Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.SystemUpdate, contentDescription = null)
                    Text("  Download update")
                }
            }
        }
    }
}

@Composable
private fun ProtectedAppCard(
    app: InstalledApp,
    onSave: (Int) -> Unit,
    onLock: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var limit by remember(app.packageName) {
        mutableIntStateOf(UsageStore.appDailyLimitMinutes(context, app.packageName))
    }
    var savedLimit by remember(app.packageName) {
        mutableIntStateOf(UsageStore.appDailyLimitMinutes(context, app.packageName))
    }
    var lastHapticLimit by remember(app.packageName) { mutableIntStateOf(limit) }
    var confirmRemove by remember(app.packageName) { mutableStateOf(false) }
    val remaining = UsageStore.appRemainingMillis(context, app.packageName)
    val used = UsageStore.appUsedMillis(context, app.packageName)
    val allowedMillis = savedLimit.toLong() * 60_000L
    val progress = if (allowedMillis > 0L) (remaining.toFloat() / allowedMillis).coerceIn(0f, 1f) else 0f
    val manuallyLocked = UsageStore.isManuallyLocked(context, app.packageName)
    val timedOut = remaining <= 0L

    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF202620)), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(app.label, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            manuallyLocked -> "Locked manually"
                            timedOut -> "Daily limit reached"
                            else -> "${UsageStore.formatDuration(remaining)} remaining today"
                        },
                        color = if (manuallyLocked || timedOut) Color(0xFFFFB4AB) else Color(0xFFB8F36B),
                        fontSize = 12.sp
                    )
                    Text("Used today: ${UsageStore.formatDuration(used)}", color = Color(0xFFADB5AA), fontSize = 11.sp)
                }
                Icon(Icons.Outlined.Security, contentDescription = "Protected app")
            }
            Text("Saved daily limit: $savedLimit minutes", color = Color(0xFFADB5AA), fontSize = 12.sp)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color(0xFF394139)
            )
            Text("New limit: $limit minutes", color = Color(0xFFADB5AA), fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    limit = 2
                    lastHapticLimit = 2
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }) { Text("2 min test") }
            }
            Slider(
                value = limit.toFloat(),
                onValueChange = { value ->
                    val nextLimit = value.toInt().coerceIn(2, 480)
                    limit = nextLimit
                    if (nextLimit != lastHapticLimit) {
                        lastHapticLimit = nextLimit
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                },
                valueRange = 2f..480f,
                steps = 0
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onSave(limit)
                        savedLimit = limit
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Save limit") }
                OutlinedButton(onClick = onLock, modifier = Modifier.weight(1f)) { Text("Lock now") }
            }
            TextButton(onClick = { confirmRemove = true }, modifier = Modifier.align(Alignment.End)) {
                Text("Remove protection", color = Color(0xFFFFB4AB))
            }
        }
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove ${app.label}?") },
            text = { Text("This app will no longer be monitored or locked by AutoLock. Its saved daily limit remains on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove()
                }) { Text("Remove protection") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancel") }
            }
        )
    }
}


@Composable
private fun UniversalUnlockScreen(
    hasQr: Boolean,
    qrBitmap: Bitmap?,
    message: String,
    onCreateQr: () -> Unit,
    onPrintQr: () -> Unit,
    onScanQr: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("UNIVERSAL ACCESS", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Text("Unlock", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("One reusable key for all your protected apps.", color = Color(0xFFADB5AA), fontSize = 13.sp)
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.QrCode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("YOUR UNIVERSAL QR KEY", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Text(
                    if (hasQr) "A key is registered on this device. It unlocks all currently locked protected apps and resets their daily timers."
                    else "No key has been created yet. Create one to unlock all protected apps with a single scan.",
                    color = Color(0xFFADB5AA), fontSize = 13.sp, lineHeight = 19.sp
                )
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Universal AutoLock QR key",
                        modifier = Modifier.align(Alignment.CenterHorizontally).size(240.dp)
                            .background(Color.White, RoundedCornerShape(14.dp)).padding(10.dp)
                    )
                    Text("Keep this code private. Anyone with a copy can use it to unlock your protected apps.", color = Color(0xFFADB5AA), fontSize = 12.sp)
                    OutlinedButton(onClick = onPrintQr, modifier = Modifier.fillMaxWidth()) { Text("Print QR key") }
                } else {
                    Text("The QR image is shown here after you create the key. AutoLock stores a verifier, not the displayed secret.", color = Color(0xFF899187), fontSize = 12.sp)
                }
                Button(onClick = onCreateQr, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.QrCode, contentDescription = null)
                    Text(if (hasQr) "  Replace universal key" else "  Create universal key")
                }
                OutlinedButton(onClick = onScanQr, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null)
                    Text("  Scan QR to unlock all apps")
                }
                Text("Replacing the key invalidates the previous QR print. Scanning unlocks apps but does not remove them from your protected list or turn off monitoring.", color = Color(0xFF899187), fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        if (message.isNotBlank()) {
            Text(message, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
        }
    }
}

