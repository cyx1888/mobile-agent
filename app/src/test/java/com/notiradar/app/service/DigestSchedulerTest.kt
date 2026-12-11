package com.notiradar.app.service

import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DigestSchedulerTest {
    @Test
    fun resolvesTheNextWallClockOccurrence() {
        val now = ZonedDateTime.parse("2026-12-11T12:30:00+08:00[Asia/Shanghai]")
        assertEquals(now.plusDays(1), DigestScheduler.nextOccurrence(LocalTime.of(12, 30), now))
        assertEquals(now.withHour(18), DigestScheduler.nextOccurrence(LocalTime.of(18, 30), now))
    }

    @Test
    fun keepsTheConfiguredTimeAcrossDaylightSavingChanges() {
        val now = ZonedDateTime.parse("2026-03-07T22:30:00-05:00[America/New_York]")
        val expected = ZonedDateTime.parse("2026-03-08T22:30:00-04:00[America/New_York]")
        assertEquals(expected, DigestScheduler.nextOccurrence(LocalTime.of(22, 30), now))
    }
}
