package com.parker.autolock.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AnalyticsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUsageSession(session: UsageSessionEntity): Long

    @Query(
        "UPDATE usage_sessions SET endedAtMillis = :endedAtMillis, durationMillis = :durationMillis WHERE id = :sessionId"
    )
    suspend fun finishUsageSession(sessionId: Long, endedAtMillis: Long, durationMillis: Long)

    @Query(
        "UPDATE usage_sessions SET endedAtMillis = NULL, durationMillis = :durationMillis WHERE id = :sessionId"
    )
    suspend fun updateOpenUsageSession(sessionId: Long, durationMillis: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertActivityEvent(event: ActivityEventEntity): Long

    @Query(
        "SELECT COALESCE(SUM(durationMillis), 0) FROM usage_sessions WHERE localDate = :localDate"
    )
    suspend fun totalUsageForDay(localDate: String): Long

    @Query(
        "SELECT COALESCE(SUM(durationMillis), 0) FROM usage_sessions WHERE packageName = :packageName AND localDate = :localDate"
    )
    suspend fun appUsageForDay(packageName: String, localDate: String): Long

    @Query("DELETE FROM usage_sessions")
    suspend fun clearUsageSessions()

    @Query("DELETE FROM activity_events")
    suspend fun clearActivityEvents()

    @Query("SELECT * FROM usage_sessions ORDER BY startedAtMillis ASC")
    suspend fun allUsageSessions(): List<UsageSessionEntity>

    @Query("SELECT * FROM activity_events ORDER BY timestampMillis ASC")
    suspend fun allActivityEvents(): List<ActivityEventEntity>

    @Query(
        "SELECT * FROM usage_sessions ORDER BY startedAtMillis DESC LIMIT :limit"
    )
    suspend fun recentSessions(limit: Int): List<UsageSessionEntity>

    @Query(
        "SELECT * FROM activity_events ORDER BY timestampMillis DESC LIMIT :limit"
    )
    suspend fun recentActivity(limit: Int): List<ActivityEventEntity>

    @Query(
        "SELECT * FROM usage_sessions WHERE startedAtMillis >= :fromMillis AND startedAtMillis < :untilMillis ORDER BY startedAtMillis ASC"
    )
    suspend fun sessionsBetween(fromMillis: Long, untilMillis: Long): List<UsageSessionEntity>

    @Query(
        "SELECT * FROM activity_events WHERE timestampMillis >= :fromMillis AND timestampMillis < :untilMillis ORDER BY timestampMillis DESC"
    )
    suspend fun activityBetween(fromMillis: Long, untilMillis: Long): List<ActivityEventEntity>
}
