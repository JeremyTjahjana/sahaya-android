package id.sahaya.app
import org.junit.Assert.*
import org.junit.Test
class TripCapturePolicyTest {
    @Test fun fatigueIntervalNeverBridgesInvalidFix() {
        val a = TripFix(100_000,100_000,0.0,0.0,5f,"2026-11-24")
        val first = captureStep(CaptureState(),a,100_000,true) { _,_ -> 0.0 }
        assertNull(first.accepted)
        val b = a.copy(wall=110_000,elapsed=110_000)
        val valid = captureStep(first.next,b,110_000,true) { _,_ -> 0.0 }
        assertNull(valid.point)
        assertEquals(AcceptedFatigueSpan(100_000,110_000,false),valid.accepted)
        val invalid = captureStep(valid.next,null,115_000,true) { _,_ -> 0.0 }
        val resumed = captureStep(invalid.next,a.copy(wall=120_000,elapsed=120_000),120_000,true) { _,_ -> 0.0 }
        assertNull(resumed.accepted)
    }

    private fun fix(t: Long) = TripFix(100_000 + t, t, -6.59, 106.79, 8f, "2026-11-22")
    private fun step(s: CaptureState, t: Long) = captureStep(s, fix(t), t, true) { _, _ -> 0.0 }
    @Test fun stationaryCountsWorkButDoesNotSpamPoints() {
        val a = step(CaptureState(), 1_000)
        val b = step(a.next, 11_000)
        assertNotNull(a.point); assertNull(b.point)
        assertEquals(10_000L, b.next.activeMs); assertEquals(0L, b.next.movingMs)
    }
    @Test fun invalidFixStartsNewSegment() {
        val a = step(CaptureState(), 1_000)
        val broken = captureStep(a.next, null, 5_000, true) { _, _ -> 0.0 }
        val b = step(broken.next, 11_000)
        assertTrue(b.next.segment > a.next.segment); assertEquals(0L, b.next.activeMs)
    }
    @Test fun exactThresholdAndNoSecondNotice() {
        val a = step(CaptureState(activeMs = TRIP_REST_MS - 10_000), 1_000)
        val b = step(a.next, 11_000)
        assertTrue(b.notice)
        assertFalse(step(b.next, 21_000).notice)
    }
    @Test fun dayBoundaryBreaksLine() {
        val a = step(CaptureState(), 1_000)
        val next = fix(11_000).copy(dayKey = "2026-11-23")
        val b = captureStep(a.next, next, next.elapsed, true) { _, _ -> 0.0 }
        assertEquals(a.next.segment + 1, b.next.segment)
        assertEquals(10_000L, b.next.activeMs)
    }

    @Test fun routePointRequiresAtLeastOneHundredMetersMovement() {
        val first = captureStep(CaptureState(), fix(1_000), 1_000, true) { _, _ -> 0.0 }
        assertNotNull(first.point)
        val jitter = captureStep(first.next, fix(11_000), 11_000, true) { _, _ -> 99.0 }
        assertNull(jitter.point)
        val moved = captureStep(jitter.next, fix(21_000), 21_000, true) { _, _ -> 100.0 }
        assertNotNull(moved.point)
    }

    @Test fun hourlyForecastParserFiltersPastAndMapsWmoCodes() {
        assertEquals("Cerah", wmoWeatherDescription(0))
        assertEquals("Hujan ringan", wmoWeatherDescription(61))
        assertEquals("Hujan petir", wmoWeatherDescription(95))
        val now = java.time.LocalDateTime.of(2026, 11, 25, 14, 20)
        val items = buildHourlyForecast(
            times = listOf("2026-11-25T13:00", "2026-11-25T14:00", "2026-11-25T15:00"),
            temps = listOf(30.4, 29.6, 27.1),
            codes = listOf(0, 61, 95),
            now = now,
        )
        assertEquals(2, items.size)
        assertEquals(30, items[0].temperature)
        assertEquals("Hujan ringan", items[0].description)
        assertEquals(27, items[1].temperature)
        assertEquals("Hujan petir", items[1].description)
    }
}
