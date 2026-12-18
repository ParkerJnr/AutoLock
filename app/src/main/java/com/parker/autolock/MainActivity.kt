package com.parker.autolock

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.print.PrintHelper
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.parker.autolock.service.AppMonitorService
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val qrScanner = registerForActivityResult(ScanContract()) { result ->
        val valid = UsageStore.redeemQrKey(this, result.contents)
        if (valid) {
            AppMonitorService.refreshActiveOverlay()
            Toast.makeText(this, "QR key accepted. Today's allowance has been reset.", Toast.LENGTH_LONG).show()
        } else if (result.contents != null) {
            Toast.makeText(this, "That QR key is not valid for this AutoLock installation.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AutoLockTheme {
                var dailyLimit by remember { mutableIntStateOf(UsageStore.dailyLimitMinutes(this)) }
                var remaining by remember { mutableLongStateOf(UsageStore.remainingMillis(this)) }
                var monitoringEnabled by remember { mutableStateOf(isMonitoringEnabled()) }
                var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
                var setupMessage by remember { mutableStateOf("") }
                val lifecycleOwner = LocalLifecycleOwner.current

                // Refresh immediately when returning from Android Settings, but avoid
                // rebuilding the whole dashboard every second.
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            remaining = UsageStore.remainingMillis(this@MainActivity)
                            monitoringEnabled = isMonitoringEnabled()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                LaunchedEffect(remaining) {
                    // Keep normal dashboard polling light, but show a live countdown
                    // during the final minute so "0s" means the allowance is exhausted.
                    while (true) {
                        delay(if (remaining in 1L..60_000L) 1_000L else 15_000L)
                        remaining = UsageStore.remainingMillis(this@MainActivity)
                    }
                }

                AutoLockDashboard(
                    dailyLimit = dailyLimit,
                    remaining = remaining,
                    monitoringEnabled = monitoringEnabled,
                    hasQrKey = UsageStore.hasQrKey(this),
                    qrBitmap = qrBitmap,
                    setupMessage = setupMessage,
                    onLimitChange = { dailyLimit = it },
                    onSaveLimit = {
                        UsageStore.setDailyLimitMinutes(this, dailyLimit)
                        remaining = UsageStore.remainingMillis(this)
                        setupMessage = "Daily allowance saved."
                    },
                    onEnableMonitoring = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onCreateQr = {
                        val payload = UsageStore.createNewQrKey(this)
                        qrBitmap = createQrBitmap(payload)
                        setupMessage = "New key created. This replaces any older printed key."
                    },
                    onPrintQr = {
                        qrBitmap?.let { bitmap ->
                            PrintHelper(this).apply {
                                scaleMode = PrintHelper.SCALE_MODE_FIT
                            }.printBitmap("AutoLock printed unlock key", bitmap)
                        }
                    },
                    onScanQr = {
                        val options = ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt("Scan your printed AutoLock key")
                            setBeepEnabled(false)
                            setOrientationLocked(false)
                        }
                        qrScanner.launch(options)
                    }
                )
            }
        }
    }

    private fun createQrBitmap(payload: String): Bitmap {
        val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, 720, 720)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                pixels[rowOffset + x] =
                    if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    private fun isMonitoringEnabled(): Boolean {
        val expected = ComponentName(this, AppMonitorService::class.java)
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            val component = ComponentName.unflattenFromString(splitter.next()) ?: continue
            if (component == expected) return true
        }
        return false
    }
    @Deprecated("Deprecated by Android; retained for older activity integrations.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
    }
}

@Composable
private fun AutoLockTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Color(0xFFB8F36B),
        background = Color(0xFF090B09),
        surface = Color(0xFF151915),
        onBackground = Color(0xFFF2F4EF),
        onSurface = Color(0xFFF2F4EF)
    )
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun AutoLockDashboard(
    dailyLimit: Int,
    remaining: Long,
    monitoringEnabled: Boolean,
    hasQrKey: Boolean,
    qrBitmap: Bitmap?,
    setupMessage: String,
    onLimitChange: (Int) -> Unit,
    onSaveLimit: () -> Unit,
    onEnableMonitoring: () -> Unit,
    onCreateQr: () -> Unit,
    onPrintQr: () -> Unit,
    onScanQr: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "AUTOLOCK",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = "Your time. Your rules.",
                        fontSize = 25.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    shape = RoundedCornerShape(15.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(Modifier.padding(12.dp)) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Outlined.Security,
                            contentDescription = "AutoLock security"
                        )
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "WHATSAPP PROTECTION",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            if (remaining <= 0L) "  Allowance used" else "  ${UsageStore.formatDuration(remaining)} remaining",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp
                        )
                    }
                    Text(
                        if (monitoringEnabled) "Accessibility monitoring is enabled." else "Monitoring is not enabled yet. Android requires you to switch it on manually.",
                        color = Color(0xFFADB5AA),
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    Text("Daily allowance: ${UsageStore.formatDuration(dailyLimit * 60_000L)}")
                    Slider(
                        value = dailyLimit.toFloat(),
                        onValueChange = { onLimitChange(it.toInt().coerceIn(15, 480)) },
                        valueRange = 15f..480f,
                        steps = 14
                    )
                    Text(
                        "Move the slider to choose between 15 minutes and 8 hours per day.",
                        color = Color(0xFFADB5AA),
                        fontSize = 12.sp
                    )
                    Button(onClick = onSaveLimit, modifier = Modifier.fillMaxWidth()) {
                        Text("Save daily allowance")
                    }
                    OutlinedButton(onClick = onEnableMonitoring, modifier = Modifier.fillMaxWidth()) {
                        Text(if (monitoringEnabled) "Open accessibility settings" else "Enable AutoLock monitoring")
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("PRINTED QR KEY", fontWeight = FontWeight.Bold)
                    Text(
                        if (hasQrKey) "An unlock key is registered on this phone. Creating another key replaces the old one."
                        else "Create a private QR key, then print it and keep it somewhere safe.",
                        color = Color(0xFFADB5AA),
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    Button(onClick = onCreateQr, modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.material3.Icon(Icons.Outlined.QrCode, contentDescription = null)
                        Text("  Create or replace QR key")
                    }
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "AutoLock QR unlock key",
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .size(220.dp)
                                .background(Color.White, RoundedCornerShape(12.dp))
                                .padding(8.dp)
                        )
                        OutlinedButton(onClick = onPrintQr, modifier = Modifier.fillMaxWidth()) {
                            Text("Print QR key")
                        }
                    }
                    OutlinedButton(onClick = onScanQr, modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Outlined.QrCodeScanner,
                            contentDescription = null
                        )
                        Text("  Scan printed key to reset allowance")
                    }
                    Text(
                        "Security note: the QR is a reusable physical key. Anyone who photographs or copies it can use it. Replacing the key invalidates the previous print.",
                        color = Color(0xFFADB5AA),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            if (setupMessage.isNotBlank()) {
                Text(setupMessage, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Usage is stored locally. AutoLock does not read WhatsApp messages or send your usage data anywhere.",
                color = Color(0xFF899187),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
            Text(
                "AutoLock 0.2.0 · Daily timer and QR unlock",
                color = Color(0xFF899187),
                fontSize = 11.sp
            )
        }
    }
}
