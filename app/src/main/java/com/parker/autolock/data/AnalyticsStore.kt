package com.parker.autolock.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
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
