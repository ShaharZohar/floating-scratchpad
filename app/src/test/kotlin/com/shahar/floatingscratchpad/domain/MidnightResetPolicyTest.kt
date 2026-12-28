package com.shahar.floatingscratchpad.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class MidnightResetPolicyTest {
    private val utc = ZoneId.of("UTC")

    @Test
    fun `shouldAutoClear returns false on same calendar day`() {
        val morning = ZonedDateTime.of(2026, 12, 28, 9, 0, 0, 0, utc).toInstant().toEpochMilli()
        val evening = ZonedDateTime.of(2026, 12, 28, 23, 59, 0, 0, utc).toInstant().toEpochMilli()

        assertFalse(
            MidnightResetPolicy.shouldAutoClear(
                lastModifiedEpochMillis = morning,
                nowEpochMillis = evening,
                isEphemeralEnabled = true,
                hasContent = true,
                zoneId = utc,
            ),
        )
    }

    @Test
    fun `shouldAutoClear returns true once local midnight has passed`() {
        val lateNight = ZonedDateTime.of(2026, 12, 28, 23, 55, 0, 0, utc).toInstant().toEpochMilli()
        val nextMorning = ZonedDateTime.of(2026, 12, 29, 0, 1, 0, 0, utc).toInstant().toEpochMilli()

        assertTrue(
            MidnightResetPolicy.shouldAutoClear(
                lastModifiedEpochMillis = lateNight,
                nowEpochMillis = nextMorning,
                isEphemeralEnabled = true,
                hasContent = true,
                zoneId = utc,
            ),
        )
    }

    @Test
    fun `shouldAutoClear returns false when ephemeral mode is disabled or content is empty`() {
        val yesterday = ZonedDateTime.of(2026, 12, 27, 18, 0, 0, 0, utc).toInstant().toEpochMilli()
        val today = ZonedDateTime.of(2026, 12, 28, 8, 0, 0, 0, utc).toInstant().toEpochMilli()

        assertFalse(
            MidnightResetPolicy.shouldAutoClear(
                lastModifiedEpochMillis = yesterday,
                nowEpochMillis = today,
                isEphemeralEnabled = false,
                hasContent = true,
                zoneId = utc,
            ),
        )
        assertFalse(
            MidnightResetPolicy.shouldAutoClear(
                lastModifiedEpochMillis = yesterday,
                nowEpochMillis = today,
                isEphemeralEnabled = true,
                hasContent = false,
                zoneId = utc,
            ),
        )
    }

    @Test
    fun `millisUntilNextMidnight and formatCountdownToMidnight compute exact local delay`() {
        val time = ZonedDateTime.of(2026, 12, 28, 21, 30, 0, 0, utc).toInstant().toEpochMilli()
        val expectedMillis = (2 * 60 + 30) * 60_000L

        assertEquals(expectedMillis, MidnightResetPolicy.millisUntilNextMidnight(time, utc))
        assertEquals("2h 30m", MidnightResetPolicy.formatCountdownToMidnight(time, utc))

        val lastSeconds = ZonedDateTime.of(2026, 12, 28, 23, 59, 45, 0, utc).toInstant().toEpochMilli()
        assertEquals("<1m", MidnightResetPolicy.formatCountdownToMidnight(lastSeconds, utc))
    }
}
