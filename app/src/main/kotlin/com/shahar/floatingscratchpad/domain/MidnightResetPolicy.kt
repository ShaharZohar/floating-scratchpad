package com.shahar.floatingscratchpad.domain

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Pure time-policy governing "Ephemeral Mode" midnight auto-clear.
 *
 * Uses [java.time.Instant.atZone] (API 26+) so DST transitions and timezones
 * are handled accurately without requiring API 34+ helpers.
 */
object MidnightResetPolicy {
    private const val MIN_DELAY_MILLIS = 1_000L

    /**
     * Returns `true` when ephemeral mode is enabled, the scratchpad has content,
     * and [nowEpochMillis] falls on a later local calendar date than [lastModifiedEpochMillis].
     */
    fun shouldAutoClear(
        lastModifiedEpochMillis: Long,
        nowEpochMillis: Long,
        isEphemeralEnabled: Boolean,
        hasContent: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (!isEphemeralEnabled || !hasContent) return false
        if (lastModifiedEpochMillis <= 0L || nowEpochMillis <= lastModifiedEpochMillis) return false

        val lastDate = Instant.ofEpochMilli(lastModifiedEpochMillis).atZone(zoneId).toLocalDate()
        val nowDate = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId).toLocalDate()
        return nowDate.isAfter(lastDate)
    }

    /**
     * Returns milliseconds remaining until the next local midnight (`00:00:00`).
     */
    fun millisUntilNextMidnight(
        nowEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val nowZdt = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId)
        val nextMidnight = nowZdt.toLocalDate().plusDays(1).atStartOfDay(zoneId)
        return Duration.between(nowZdt, nextMidnight).toMillis().coerceAtLeast(MIN_DELAY_MILLIS)
    }

    /**
     * Formats the time remaining until midnight as a compact badge label
     * (e.g., `"4h 12m"`, `"2h"`, `"18m"`, or `"<1m"`).
     */
    fun formatCountdownToMidnight(
        nowEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val remainingMillis = millisUntilNextMidnight(nowEpochMillis, zoneId)
        val totalMinutes = remainingMillis / 60_000L
        if (totalMinutes < 1L) return "<1m"

        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours == 0L -> "${minutes}m"
            minutes == 0L -> "${hours}h"
            else -> "${hours}h ${minutes}m"
        }
    }
}
