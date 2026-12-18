package com.parker.autolock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parker.autolock.data.ActivityEventEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ActivityScreen(
    events: List<ActivityEventEntity>,
    filter: String,
    onFilterChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val filters = listOf("All", "Usage", "Automatic locks", "Manual locks", "QR unlocks", "Monitoring")
    val visible = events.filter { event ->
        when (filter) {
            "Usage" -> event.eventType == "USAGE"
            "Automatic locks" -> event.eventType == "AUTO_LOCK"
            "Manual locks" -> event.eventType == "MANUAL_LOCK"
            "QR unlocks" -> event.eventType == "QR_UNLOCK"
            "Monitoring" -> event.eventType == "MONITORING_CHANGED"
            else -> true
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("YOUR HISTORY", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Text("Activity", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("A local timeline of protection events recorded by AutoLock.", color = Color(0xFFADB5AA), fontSize = 13.sp)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filters) { item ->
                FilterChip(
                    selected = filter == item,
                    onClick = { onFilterChange(item) },
                    label = { Text(item) }
                )
            }
        }
        if (visible.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nothing recorded yet", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(
                        "As you use protected apps, AutoLock will add real usage and lock events here. It won't invent earlier history.",
                        color = Color(0xFFADB5AA),
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.id }) { event ->
                    val title = when (event.eventType) {
                        "AUTO_LOCK" -> "Automatic lock"
                        "MANUAL_LOCK" -> "Manual lock"
                        "QR_UNLOCK" -> "QR unlock"
                        "MONITORING_CHANGED" -> "Monitoring changed"
                        "USAGE" -> "App usage"
                        else -> event.eventType.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                    }
                    val time = remember(event.timestampMillis) {
                        SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()).format(Date(event.timestampMillis))
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(time, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                            }
                            if (!event.packageName.isNullOrBlank()) {
                                Text(event.packageName, color = Color(0xFFD7DED3), fontSize = 12.sp)
                            }
                            if (event.reason.isNotBlank()) {
                                Text(event.reason, color = Color(0xFFADB5AA), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaceholderTab(title: String, description: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(description, color = Color(0xFFADB5AA), fontSize = 14.sp, lineHeight = 21.sp)
    }
}
