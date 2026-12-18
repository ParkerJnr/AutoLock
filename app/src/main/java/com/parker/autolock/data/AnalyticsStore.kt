package com.parker.autolock.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Local-only analytics persistence. Calls are serialized on an IO scope so
 * database work never blocks the accessibility service or Compose UI thread.
 */
class AnalyticsStore private constructor(context: Context) {
    private val dao = AutoLockDatabase.getInstance(context).analyticsDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun recordEvent(
        eventType: String,
        packageName: String? = null,
        timestampMillis: Long = System.currentTimeMillis(),
        reason: String = ""
    ) {
        scope.launch {
            dao.insertActivityEvent(
                ActivityEventEntity(
                    eventType = eventType,
                    packageName = packageName,
                    timestampMillis = timestampMillis,
                    reason = reason
                )
            )
        }
    }

    suspend fun startSession(
        packageName: String,
        startedAtMillis: Long = System.currentTimeMillis()
    ): Long = dao.insertUsageSession(
        UsageSessionEntity(
            packageName = packageName,
            startedAtMillis = startedAtMillis,
            endedAtMillis = null,
            durationMillis = 0L,
            localDate = localDate(startedAtMillis)
        )
    )

    suspend fun updateOpenSession(sessionId: Long, durationMillis: Long) {
        dao.updateOpenUsageSession(sessionId, durationMillis.coerceAtLeast(0L))
    }

    /**
     * Persists a completed foreground segment. Segments crossing local midnight
     * are split so daily reports attribute each millisecond to the correct day.
     */
    fun recordUsage(packageName: String, durationMillis: Long, endedAtMillis: Long) {
        val safeDuration = durationMillis.coerceAtLeast(0L)
        if (safeDuration == 0L) return
        scope.launch {
            val overallStart = endedAtMillis - safeDuration
            var segmentStart = overallStart
            while (segmentStart < endedAtMillis) {
                val calendar = Calendar.getInstance().apply { timeInMillis = segmentStart }
                val nextMidnight = (calendar.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    add(Calendar.DAY_OF_MONTH, 1)
                }.timeInMillis
                val segmentEnd = minOf(endedAtMillis, nextMidnight)
                val segmentDuration = segmentEnd - segmentStart
                if (segmentDuration <= 0L) break
                dao.insertUsageSession(
                    UsageSessionEntity(
                        packageName = packageName,
                        startedAtMillis = segmentStart,
                        endedAtMillis = segmentEnd,
                        durationMillis = segmentDuration,
                        localDate = localDate(segmentStart)
                    )
                )
                segmentStart = segmentEnd
            }
        }
    }

    suspend fun recentActivity(limit: Int = 100): List<ActivityEventEntity> =
        dao.recentActivity(limit.coerceIn(1, 500))

    suspend fun recentSessions(limit: Int = 200): List<UsageSessionEntity> =
        dao.recentSessions(limit.coerceIn(1, 500))

    suspend fun activityBetween(fromMillis: Long, untilMillis: Long): List<ActivityEventEntity> =
        dao.activityBetween(fromMillis, untilMillis)

    suspend fun sessionsBetween(fromMillis: Long, untilMillis: Long): List<UsageSessionEntity> =
        dao.sessionsBetween(fromMillis, untilMillis)

    suspend fun clearHistory() {
        dao.clearUsageSessions()
        dao.clearActivityEvents()
    }

    suspend fun exportHistoryCsv(): String {
        val sessions = dao.allUsageSessions()
        val events = dao.allActivityEvents()
        val output = StringBuilder("Type,App,Started,Ended,Duration milliseconds,Local date,Details\\n")
        fun cell(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        sessions.forEach { row ->
            output.append(listOf(
                "USAGE",
                row.packageName,
                dateFormat.format(Date(row.startedAtMillis)),
                row.endedAtMillis?.let { dateFormat.format(Date(it)) } ?: "",
                row.durationMillis.toString(),
                row.localDate,
                ""
            ).joinToString(",") { cell(it) }).append('\\n')
        }
        events.forEach { row ->
            output.append(listOf(
                row.eventType,
                row.packageName.orEmpty(),
                dateFormat.format(Date(row.timestampMillis)),
                "",
                "",
                localDate(row.timestampMillis),
                row.reason
            ).joinToString(",") { cell(it) }).append('\\n')
        }
        return output.toString()
    }

    suspend fun finishSession(
        sessionId: Long,
        endedAtMillis: Long,
        durationMillis: Long
    ) {
        dao.finishUsageSession(
            sessionId,
            endedAtMillis,
            durationMillis.coerceAtLeast(0L)
        )
    }

    companion object {
        @Volatile private var INSTANCE: AnalyticsStore? = null

        fun getInstance(context: Context): AnalyticsStore =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: AnalyticsStore(context.applicationContext).also {
                    INSTANCE = it
                }
            }

        fun localDate(timestampMillis: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMillis))
    }
}
