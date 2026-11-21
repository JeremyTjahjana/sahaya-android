package id.sahaya.app

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseBehaviorTest {
    @Test fun airBandsUseBmkgBoundaries() {
        for ((pm25, category) in listOf(
            15.5 to "Baik", 15.6 to "Sedang", 55.4 to "Sedang", 55.5 to "Tidak sehat",
            150.5 to "Sangat tidak sehat", 250.5 to "Berbahaya"
        )) assertEquals(category, pm25Band(pm25).category)
    }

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
