package com.parker.autolock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SettingsScreen(
    monitoring: Boolean,
    usageAccess: Boolean,
    updateMessage: String,
    updateAvailable: Boolean,
    onOpenMonitoring: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onExportHistory: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmClear by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("PREFERENCES & CONTROL", color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Text("Settings", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Manage AutoLock permissions, behaviour and privacy.", color = Color(0xFFADB5AA), fontSize = 13.sp)
        }

        SettingsGroup(title = "PROTECTION", icon = {
            Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            SettingsStatusRow("Accessibility monitoring",
                if (monitoring) "Enabled" else "Not enabled", monitoring)
            Text("Allows AutoLock to detect protected apps and show the lock screen.",
                color = Color(0xFFADB5AA), fontSize = 12.sp)
            Button(onClick = onOpenMonitoring, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Accessibility, contentDescription = null)
                Text(if (monitoring) "  Manage accessibility permission" else "  Enable monitoring")
            }
            SettingsStatusRow("Usage Access",
                if (usageAccess) "Granted" else "Not granted", usageAccess)
            Text("Improves foreground-app detection and usage-time accuracy.",
                color = Color(0xFFADB5AA), fontSize = 12.sp)
            OutlinedButton(onClick = onOpenUsageAccess, modifier = Modifier.fillMaxWidth()) {
                Text(if (usageAccess) "Manage Usage Access" else "Grant Usage Access")
            }
        }

        SettingsGroup(title = "BEHAVIOUR", icon = {
            Icon(Icons.Outlined.Vibration, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            Text("Limit sliders provide haptic feedback while adjusting. Locking and unlocking remain controlled by your per-app limits and universal QR key.",
                color = Color(0xFFADB5AA), fontSize = 12.sp, lineHeight = 18.sp)
        }

        SettingsGroup(title = "APPEARANCE", icon = {
            Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            SettingsStatusRow("AMOLED dark interface", "Always on", true)
            Text("AutoLock uses a black interface with emerald accents to keep the display clean and reduce lighting on OLED screens.",
                color = Color(0xFFADB5AA), fontSize = 12.sp, lineHeight = 18.sp)
        }

        SettingsGroup(title = "UPDATES", icon = {
            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            SettingsStatusRow("Update checker", "Automatic", true)
            Text(if (updateAvailable) "A newer version is available. Open Home to review and install it."
                else updateMessage, color = Color(0xFFADB5AA), fontSize = 12.sp, lineHeight = 18.sp)
        }

        SettingsGroup(title = "ANALYTICS & PRIVACY", icon = {
            Icon(Icons.Outlined.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            SettingsStatusRow("Usage history", "Stored on this device", true)
            Text("Usage sessions and protection events are stored in AutoLock's local database. No account or cloud analytics are used. AutoLock does not inspect message contents.",
                color = Color(0xFFADB5AA), fontSize = 12.sp, lineHeight = 18.sp)
            Text("Analytics history is separate from protected-app selections, daily limits and your QR key.",
                color = Color(0xFFADB5AA), fontSize = 12.sp, lineHeight = 18.sp)
            OutlinedButton(onClick = onExportHistory, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Analytics, contentDescription = null)
                Text("  Export history as CSV")
            }
            OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Clear analytics history", color = Color(0xFFFFB4AB))
            }
        }

        SettingsGroup(title = "ABOUT", icon = {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            Text("AutoLock · Multi-app protection", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text("Version 0.3.0", color = Color(0xFFADB5AA), fontSize = 12.sp)
            Text("Designed to help you manage time spent in selected apps.", color = Color(0xFFADB5AA), fontSize = 12.sp)
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear analytics history?") },
            text = { Text("This permanently deletes recorded usage sessions and protection events from this device. Protected apps, daily limits, monitoring settings and your QR key will remain unchanged.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearHistory()
                }) { Text("Clear history", color = Color(0xFFFFB4AB)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    icon: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                icon()
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
            }
            content()
        }
    }
}

@Composable
private fun SettingsStatusRow(label: String, value: String, positive: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color(0xFFD7DED3), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(value, color = if (positive) MaterialTheme.colorScheme.primary else Color(0xFFFFB4AB),
            fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
