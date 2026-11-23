package id.sahaya.app

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseBehaviorTest {
    @Test fun movementRejectsBadAccuracyStationaryAndGaps() {
        assertEquals(10_000L, movementMillis(10_000, 50f, 5f))
        assertEquals(0L, movementMillis(10_000, 2f, 5f))
        assertEquals(0L, movementMillis(10_000, 50f, 41f))
        assertEquals(0L, movementMillis(50_000, 500f, 5f))
    }

    @Test fun reminderSkipsPassedStartAndUnscheduledDays() {
        val schedule = WorkSchedule(setOf(DayOfWeek.MONDAY), LocalTime.of(7, 0), LocalTime.of(17, 0))
        val morning = ZonedDateTime.parse("2026-11-23T06:00:00+07:00[Asia/Jakarta]")
        assertEquals(morning.plusHours(1), nextWorkStart(schedule, morning))
        assertEquals(morning.plusWeeks(1).plusHours(1), nextWorkStart(schedule, morning.plusHours(2)))
    }
}
