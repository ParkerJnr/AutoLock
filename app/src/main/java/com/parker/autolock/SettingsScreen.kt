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
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Text("Settings", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.4).sp)

        SettingsGroup(title = "PROTECTION", icon = {
            Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            SettingsStatusRow("Accessibility monitoring",
                if (monitoring) "Enabled" else "Not enabled", monitoring)
             Button(onClick = onOpenMonitoring, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Accessibility, contentDescription = null)
                Text(if (monitoring) "  Manage accessibility permission" else "  Enable monitoring")
            }
            SettingsStatusRow("Usage Access",
                if (usageAccess) "Granted" else "Not granted", usageAccess)
             OutlinedButton(onClick = onOpenUsageAccess, modifier = Modifier.fillMaxWidth()) {
                Text(if (usageAccess) "Manage Usage Access" else "Grant Usage Access")
            }
        }

         SettingsGroup(title = "APPEARANCE", icon = {
            Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            SettingsStatusRow("AMOLED dark interface", "Always on", true)
         }

        SettingsGroup(title = "UPDATES", icon = {
            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            SettingsStatusRow("Update checker", "Automatic", true)
            if (updateAvailable) Text("Update available", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
            else Text(updateMessage, color = Color(0xFFC5CEC5), fontSize = 12.sp)
        }

        SettingsGroup(title = "ANALYTICS & PRIVACY", icon = {
            Icon(Icons.Outlined.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }) {
            SettingsStatusRow("Usage history", "Stored on this device", true)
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
            Text("Version ${BuildConfig.VERSION_NAME}", color = Color(0xFFC5CEC5), fontSize = 12.sp)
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
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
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
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
