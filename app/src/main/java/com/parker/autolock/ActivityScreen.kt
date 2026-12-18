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
import com.parker.autolock.data.UsageSessionEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ActivityTimelineItem(
    val key: String,
    val timestamp: Long,
    val title: String,
    val packageName: String?,
    val detail: String
)

@Composable
internal fun ActivityScreen(
    events: List<ActivityEventEntity>,
    sessions: List<UsageSessionEntity>,
    filter: String,
    onFilterChange: (String) -> Unit,
    appLabels: Map<String, String>,
    modifier: Modifier = Modifier
) {
    val filters = listOf("All", "Usage", "Automatic locks", "Manual locks", "QR unlocks", "Monitoring")
    val eventItems = events.mapNotNull { event ->
        val title = when (event.eventType) {
            "AUTO_LOCK" -> "Automatic lock"
            "MANUAL_LOCK" -> "Manual lock"
            "QR_UNLOCK" -> "QR unlock"
            "MONITORING_CHANGED" -> "Monitoring changed"
            else -> null
        } ?: return@mapNotNull null
        ActivityTimelineItem("event-${event.id}", event.timestampMillis, title, event.packageName, event.reason)
    }
    // The monitor writes short accounting segments. Merge neighbouring
    // segments for the same app into readable timeline entries.
    val usageItems = sessions
        .sortedBy { it.startedAtMillis }
        .fold(mutableListOf<MutableList<UsageSessionEntity>>()) { groups, session ->
            val previous = groups.lastOrNull()
            val previousEnd = previous?.lastOrNull()?.endedAtMillis
                ?: previous?.lastOrNull()?.let { it.startedAtMillis + it.durationMillis }
            if (previous != null &&
                previous.last().packageName == session.packageName &&
                previous.last().localDate == session.localDate &&
                previousEnd != null &&
                session.startedAtMillis - previousEnd in 0L..45_000L
            ) {
                previous.add(session)
            } else {
                groups.add(mutableListOf(session))
            }
            groups
        }
        .map { group ->
            val first = group.first()
            val duration = group.sumOf { it.durationMillis.coerceAtLeast(0L) }
            val mins = duration / 60_000L
            val secs = (duration % 60_000L) / 1_000L
            ActivityTimelineItem(
                "usage-${first.id}",
                first.startedAtMillis,
                "Protected app usage",
                first.packageName,
                "Recorded ${mins}m ${secs}s"
            )
        }
    val allItems = (eventItems + usageItems).filter { item ->
        when (filter) {
            "Usage" -> item.key.startsWith("usage-")
            "Automatic locks" -> item.title == "Automatic lock"
            "Manual locks" -> item.title == "Manual lock"
            "QR unlocks" -> item.title == "QR unlock"
            "Monitoring" -> item.title == "Monitoring changed"
            else -> true
        }
    }.sortedByDescending { it.timestamp }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("YOUR HISTORY", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Text("Activity", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("A local timeline of protected usage and security events.", color = Color(0xFFADB5AA), fontSize = 13.sp)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filters) { item ->
                FilterChip(selected = filter == item, onClick = { onFilterChange(item) }, label = { Text(item) })
            }
        }
        if (allItems.isEmpty()) {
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
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(allItems, key = { it.key }) { item ->
                    val time = remember(item.timestamp) {
                        SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()).format(Date(item.timestamp))
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(time, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                            }
                            if (!item.packageName.isNullOrBlank()) {
                                Text(appLabels[item.packageName] ?: item.packageName, color = Color(0xFFD7DED3), fontSize = 12.sp)
                            }
                            if (item.detail.isNotBlank()) {
                                Text(item.detail, color = Color(0xFFADB5AA), fontSize = 12.sp)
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
