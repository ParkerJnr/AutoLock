package com.parker.autolock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parker.autolock.data.ActivityEventEntity
import com.parker.autolock.data.UsageSessionEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale


internal fun insightPeriodBounds(period: String): Pair<Long, Long> {
    val today = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val until = today.timeInMillis
    val from = (today.clone() as Calendar).apply {
        when (period) {
            "Yesterday" -> add(Calendar.DAY_OF_MONTH, -1)
            "7 days" -> add(Calendar.DAY_OF_MONTH, -6)
            "30 days" -> add(Calendar.DAY_OF_MONTH, -29)
        }
    }.timeInMillis
    val end = if (period == "Yesterday") until else System.currentTimeMillis()
    return from to end
}

private data class InsightAppUsage(val packageName: String, val durationMillis: Long)

@Composable
internal fun InsightsScreen(
    sessions: List<UsageSessionEntity>,
    events: List<ActivityEventEntity>,
    period: String,
    onPeriodChange: (String) -> Unit,
    appLabels: Map<String, String>,
    protectedAppCount: Int,
    modifier: Modifier = Modifier
) {
    val periods = listOf("Today", "Yesterday", "7 days", "30 days")
    val dailyTotals = sessions.groupBy { it.localDate }
        .mapValues { (_, rows) -> rows.sumOf { it.durationMillis.coerceAtLeast(0L) } }
        .toSortedMap()
    val appTotals = sessions.groupBy { it.packageName }
        .map { (pkg, rows) -> InsightAppUsage(pkg, rows.sumOf { it.durationMillis.coerceAtLeast(0L) }) }
        .sortedByDescending { it.durationMillis }
    val totalMillis = sessions.sumOf { it.durationMillis.coerceAtLeast(0L) }
    val dayCount = when (period) { "Yesterday" -> 1; "7 days" -> 7; "30 days" -> 30; else -> 1 }
    val averageMillis = if (dayCount > 0) totalMillis / dayCount else 0L
    val automaticLocks = events.count { it.eventType == "AUTO_LOCK" }
    val manualLocks = events.count { it.eventType == "MANUAL_LOCK" }
    val qrUnlocks = events.count { it.eventType == "QR_UNLOCK" }
    val maxDaily = (dailyTotals.values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val hourlyTotals = sessions.groupBy { row ->
        Calendar.getInstance().apply { timeInMillis = row.startedAtMillis }.get(Calendar.HOUR_OF_DAY)
    }.mapValues { (_, rows) -> rows.sumOf { it.durationMillis.coerceAtLeast(0L) } }
        .entries.sortedByDescending { it.value }.take(6)
    val mostUsed = appTotals.firstOrNull()
    val leastUsed = appTotals.lastOrNull()

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("YOUR USAGE", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Text("Insights", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Real usage recorded on this device. No estimated or backfilled history.", color = Color(0xFFADB5AA), fontSize = 13.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            periods.forEach { item ->
                FilterChip(selected = period == item, onClick = { onPeriodChange(item) }, label = { Text(item) })
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("TOTAL USAGE", formatInsightDuration(totalMillis), Modifier.weight(1f))
                    MetricCard("DAILY AVERAGE", formatInsightDuration(averageMillis), Modifier.weight(1f))
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("MOST & LEAST USED", color = Color.White, fontWeight = FontWeight.SemiBold)
                        if (mostUsed == null) {
                            Text("App rankings will appear after AutoLock records usage.", color = Color(0xFFADB5AA), fontSize = 13.sp)
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("MOST USED", color = Color(0xFFADB5AA), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    Text(appLabels[mostUsed.packageName] ?: mostUsed.packageName, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    Text(formatInsightDuration(mostUsed.durationMillis), color = Color(0xFFADB5AA), fontSize = 12.sp)
                                }
                                if (leastUsed != null) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("LEAST USED", color = Color(0xFFADB5AA), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text(appLabels[leastUsed.packageName] ?: leastUsed.packageName, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text(formatInsightDuration(leastUsed.durationMillis), color = Color(0xFFADB5AA), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("PEAK USAGE HOURS", color = Color.White, fontWeight = FontWeight.SemiBold)
                        if (hourlyTotals.isEmpty()) {
                            Text("Hourly patterns will appear when usage is recorded.", color = Color(0xFFADB5AA), fontSize = 13.sp)
                        } else {
                            val peak = hourlyTotals.maxOf { it.value }.coerceAtLeast(1L)
                            hourlyTotals.forEach { (hour, duration) ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(String.format(Locale.getDefault(), "%02d:00", hour), color = Color(0xFFD7DED3), fontSize = 11.sp,
                                        modifier = Modifier.width(48.dp))
                                    androidx.compose.material3.LinearProgressIndicator(
                                        progress = { (duration.toFloat() / peak).coerceIn(0f, 1f) },
                                        modifier = Modifier.weight(1f).height(7.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = Color(0xFF29332C)
                                    )
                                    Text(formatInsightDuration(duration), color = Color(0xFFADB5AA), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("PROTECTION ACTIVITY", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SmallStat("Auto locks", automaticLocks.toString())
                            SmallStat("Manual locks", manualLocks.toString())
                            SmallStat("QR unlocks", qrUnlocks.toString())
                        }
                        Text("Protected apps: $protectedAppCount", color = Color(0xFFADB5AA), fontSize = 12.sp)
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("DAILY USAGE", color = Color.White, fontWeight = FontWeight.SemiBold)
                        if (dailyTotals.isEmpty()) {
                            Text("No usage recorded for this period yet.", color = Color(0xFFADB5AA), fontSize = 13.sp)
                        } else {
                            dailyTotals.forEach { (date, duration) ->
                                val dayLabel = remember(date) {
                                    runCatching {
                                        SimpleDateFormat("EEE, MMM d", Locale.getDefault())
                                            .format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date) ?: Date())
                                    }.getOrDefault(date)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(dayLabel, color = Color(0xFFD7DED3), fontSize = 12.sp)
                                        Text(formatInsightDuration(duration), color = Color(0xFFD7DED3), fontSize = 12.sp)
                                    }
                                    androidx.compose.material3.LinearProgressIndicator(
                                        progress = { (duration.toFloat() / maxDaily).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(7.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = Color(0xFF29332C)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("APP BREAKDOWN", color = Color.White, fontWeight = FontWeight.SemiBold)
                        if (appTotals.isEmpty()) {
                            Text("Your protected-app breakdown will appear here after usage is recorded.", color = Color(0xFFADB5AA), fontSize = 13.sp)
                        } else {
                            appTotals.forEach { app ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(appLabels[app.packageName] ?: app.packageName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text(app.packageName, color = Color(0xFF899187), fontSize = 10.sp)
                                    }
                                    Text(formatInsightDuration(app.durationMillis), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
            if (sessions.isEmpty() && events.isEmpty()) {
                item {
                    Text(
                        "AutoLock starts building your reports from the moment it records activity. Earlier usage is not available to import.",
                        color = Color(0xFF899187),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = Color(0xFF111713)), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = Color(0xFFADB5AA), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(value, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SmallStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(value, color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color(0xFFADB5AA), fontSize = 10.sp)
    }
}

private fun formatInsightDuration(millis: Long): String {
    val minutes = (millis.coerceAtLeast(0L) / 60_000L)
    val hours = minutes / 60L
    val remainingMinutes = minutes % 60L
    return if (hours > 0L) "${hours}h ${remainingMinutes}m" else "${remainingMinutes}m"
}
