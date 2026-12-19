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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        // Request Samsung's high-refresh display mode when available. Android may
        // still choose a lower rate for battery, thermal, or system-policy reasons.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            window.attributes = window.attributes.apply { preferredRefreshRate = 120f }
        }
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
                val coroutineScope = rememberCoroutineScope()
                var apps by remember { mutableStateOf(emptyList<InstalledApp>()) }
                LaunchedEffect(Unit) {
                    apps = withContext(Dispatchers.IO) { loadLaunchableApps() }
                }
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
            primary = Color(0xFF43D995),
            background = Color(0xFF000000),
            surface = Color(0xFF0D120F),
            onBackground = Color(0xFFF2F4EF),
            onSurface = Color(0xFFF2F4EF),
            onSurfaceVariant = Color(0xFFE0E6DF)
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
    val appLookup = remember(apps) { apps.associateBy { it.packageName } }
    val appLabels = remember(apps) { apps.associate { it.packageName to it.label } }
    val selectedApps = remember(protectedPackages, appLookup) {
        protectedPackages.map { pkg ->
            appLookup[pkg] ?: InstalledApp(pkg, pkg)
        }.sortedBy { it.label.lowercase() }
    }

    var selectedTab by remember { mutableStateOf("Home") }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var historyRefresh by remember { mutableIntStateOf(0) }
    var activityItems by remember { mutableStateOf(emptyList<com.parker.autolock.data.ActivityEventEntity>()) }
    var usageSessions by remember { mutableStateOf(emptyList<com.parker.autolock.data.UsageSessionEntity>()) }
    var activityFilter by remember { mutableStateOf("All") }
    var insightsSessions by remember { mutableStateOf(emptyList<com.parker.autolock.data.UsageSessionEntity>()) }
    var insightsEvents by remember { mutableStateOf(emptyList<com.parker.autolock.data.ActivityEventEntity>()) }
    var insightsPeriod by remember { mutableStateOf("Today") }

    LaunchedEffect(selectedTab, historyRefresh) {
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

    LaunchedEffect(selectedTab, insightsPeriod, historyRefresh) {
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
            NavigationBar(
                modifier = Modifier.height(64.dp),
                containerColor = Color(0xFF090D0A),
                tonalElevation = 0.dp
            ) {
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
                        label = { Text(tab, fontSize = 10.sp, fontWeight = FontWeight.Medium) },
                        alwaysShowLabel = false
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
                appLabels = appLabels,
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
                onExportHistory = {
                    coroutineScope.launch {
                        val csv = runCatching { AnalyticsStore.getInstance(context).exportHistoryCsv() }
                            .getOrElse { "Unable to export AutoLock history." }
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT, "AutoLock analytics history")
                            putExtra(Intent.EXTRA_TEXT, csv)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Export AutoLock history"))
                    }
                },
                onClearHistory = {
                    coroutineScope.launch {
                        runCatching { AnalyticsStore.getInstance(context).clearHistory() }
                            .onSuccess {
                                historyRefresh++
                                Toast.makeText(context, "Analytics history cleared.", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure {
                                Toast.makeText(context, "Couldn't clear analytics history.", Toast.LENGTH_LONG).show()
                            }
                    }
                },
                modifier = Modifier.padding(innerPadding)
            )
            else -> HomeDashboard(
                modifier = Modifier.padding(innerPadding),
                selectedApps = selectedApps,
                monitoring = monitoring,
                usageAccess = usageAccess,
                updateInfo = updateInfo,
                updateCheckMessage = updateCheckMessage,
                updateProgress = updateProgress,
                updateDownloading = updateDownloading,
                updateDownloadComplete = updateDownloadComplete,
                updateDownloadFailed = updateDownloadFailed,
                message = message,
                onPickApps = onPickApps,
                onMonitoring = onMonitoring,
                onUsageAccess = onUsageAccess,
                onDownloadUpdate = onDownloadUpdate,
                onInstallUpdate = onInstallUpdate,
                onSaveLimit = onSaveLimit,
                onLockNow = onLockNow,
                onRemoveApp = { app -> onToggleApp(app, false) }
            )
        }
    }
}


@Composable
private fun HomeDashboard(
    modifier: Modifier = Modifier,
    selectedApps: List<InstalledApp>,
    monitoring: Boolean,
    usageAccess: Boolean,
    updateInfo: UpdateInfo?,
    updateCheckMessage: String,
    updateProgress: Int,
    updateDownloading: Boolean,
    updateDownloadComplete: Boolean,
    updateDownloadFailed: Boolean,
    message: String,
    onPickApps: () -> Unit,
    onMonitoring: () -> Unit,
    onUsageAccess: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onSaveLimit: (String, Int) -> Unit,
    onLockNow: (String) -> Unit,
    onRemoveApp: (InstalledApp) -> Unit
) {
    val context = LocalContext.current
    var dashboardTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            dashboardTick++
        }
    }
    val lockedCount = remember(selectedApps, dashboardTick) {
        selectedApps.count {
            UsageStore.isManuallyLocked(context, it.packageName) ||
                UsageStore.appRemainingMillis(context, it.packageName) <= 0L
        }
    }
    val statusColor = if (monitoring && usageAccess) MaterialTheme.colorScheme.primary else Color(0xFFFFC36B)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "dashboard_header") {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("AutoLock", fontSize = 27.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.5).sp)
                    Text("App protection", color = Color(0xFFADB5AA), fontSize = 12.sp)
                }
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFF10251B)) {
                    Box(Modifier.padding(13.dp)) {
                        Icon(Icons.Outlined.Security, contentDescription = "AutoLock protection",
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item(key = "protection_status") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF102018)),
                shape = RoundedCornerShape(26.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(50), color = if (monitoring) Color(0xFF17452F) else Color(0xFF49351B)) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).background(statusColor, RoundedCornerShape(50)))
                                Text(if (monitoring) "MONITORING ON" else "MONITORING OFF",
                                    color = statusColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Outlined.Security, contentDescription = null, tint = statusColor)
                    }
                    Text(
                        when {
                            !monitoring -> "Protection is off"
                            !usageAccess -> "Almost ready"
                            else -> "Protection is active"
                        },
                        fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White
                    )
                    if (!monitoring || !usageAccess) {
                        Text(
                            if (!monitoring) "Enable Accessibility to start." else "Grant Usage Access for accurate tracking.",
                            color = Color(0xFFB7C4BA), fontSize = 12.sp
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DashboardStat(selectedApps.size.toString(), "PROTECTED APPS", Modifier.weight(1f))
                        DashboardStat(lockedCount.toString(), "CURRENTLY LOCKED", Modifier.weight(1f))
                    }
                    if (!monitoring || !usageAccess) {
                        Button(
                            onClick = if (!monitoring) onMonitoring else onUsageAccess,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (!monitoring) "Enable monitoring" else "Grant Usage Access") }
                    }
                }
            }
        }

        item(key = "protected_apps_header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Protected apps", fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = onPickApps) { Text("＋ Add apps") }
            }
        }

        if (selectedApps.isEmpty()) {
            item(key = "empty_protected_apps") {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF151B17)),
                    shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp))
                        Text("Nothing protected yet", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Choose the apps you want AutoLock to monitor. Each app gets its own daily limit.",
                            color = Color(0xFFADB5AA), fontSize = 13.sp, lineHeight = 19.sp)
                        Button(onClick = onPickApps, modifier = Modifier.fillMaxWidth()) { Text("Choose apps") }
                    }
                }
            }
        } else {
            items(selectedApps, key = { it.packageName }) { app ->
                ProtectedAppCard(
                    app = app,
                    onSave = { onSaveLimit(app.packageName, it) },
                    onLock = { onLockNow(app.packageName) },
                    onRemove = { onRemoveApp(app) }
                )
            }
        }

        if (updateInfo != null) {
            item(key = "update_card") {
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
            }
        }

        if (message.isNotBlank()) {
            item(key = "dashboard_message") {
                Text(message, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            }
        }
    }
}
@Composable
private fun DashboardStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Color(0xFF172D21), RoundedCornerShape(16.dp)).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(value, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color(0xFF9DB4A3), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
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
    var expanded by remember(app.packageName) { mutableStateOf(false) }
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
    val progress = if (allowedMillis > 0L) (used.toFloat() / allowedMillis).coerceIn(0f, 1f) else 0f
    val manuallyLocked = UsageStore.isManuallyLocked(context, app.packageName)
    val timedOut = remaining <= 0L
    val locked = manuallyLocked || timedOut

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF151B17)),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(app.label, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        when {
                            manuallyLocked -> "Locked manually"
                            timedOut -> "Daily limit reached"
                            else -> "${UsageStore.formatDuration(remaining)} remaining today"
                        },
                        color = if (locked) Color(0xFFFFB4AB) else MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (locked) Color(0xFF3A2423) else Color(0xFF173426)
                ) {
                    Text(if (locked) "LOCKED" else "ACTIVE",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        color = if (locked) Color(0xFFFFB4AB) else MaterialTheme.colorScheme.primary,
                        fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Used today · ${UsageStore.formatDuration(used)}", color = Color(0xFFADB5AA), fontSize = 11.sp)
                Text("Limit · ${savedLimit}m", color = Color(0xFFADB5AA), fontSize = 11.sp)
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = if (locked) Color(0xFFFF8A80) else MaterialTheme.colorScheme.primary,
                trackColor = Color(0xFF29332C)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.weight(1f)) {
                    Text(if (expanded) "Close settings" else "Manage limit")
                }
                Button(onClick = onLock, modifier = Modifier.weight(1f)) { Text("Lock now") }
            }
            if (expanded) {
                Divider(color = Color(0xFF29332C))
                Text("Daily limit · $limit minutes", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = {
                        limit = 2
                        lastHapticLimit = 2
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }) { Text("2 min test") }
                    TextButton(onClick = {
                        onSave(limit)
                        savedLimit = limit
                    }) { Text("Save limit") }
                }
                TextButton(onClick = { confirmRemove = true }, modifier = Modifier.align(Alignment.End)) {
                    Text("Remove protection", color = Color(0xFFFFB4AB))
                }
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

