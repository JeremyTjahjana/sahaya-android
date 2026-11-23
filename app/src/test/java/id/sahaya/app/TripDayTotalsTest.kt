package id.sahaya.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class TripDayTotalsTest {
    @Test fun workSecondsSplitAtWibMidnight() {
        val end = Instant.parse("2026-11-23T17:00:05Z").toEpochMilli()
        assertEquals(mapOf("2026-11-23" to 7_000L, "2026-11-24" to 5_000L), splitTripWork(end, 12_000L))
    }
    @Test fun ordinaryIntervalAndGap() {
        val end = Instant.parse("2026-11-23T05:00:00Z").toEpochMilli()
        assertEquals(mapOf("2026-11-23" to 10_000L), splitTripWork(end, 10_000L))
        assertEquals(emptyMap<String, Long>(), splitTripWork(end, 0L))
    }
}
