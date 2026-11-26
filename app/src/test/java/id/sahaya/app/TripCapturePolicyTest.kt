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

    @Test fun routePointRequiresMovingAndAdaptsToAccuracy() {
        val first = captureStep(CaptureState(), fix(1_000), 1_000, true) { _, _ -> 0.0 }
        assertNotNull(first.point)
        // Stationary bounce (moving == false because 25m < 30m accuracy) NEVER saves a point!
        val stationaryBounce = captureStep(first.next, fix(11_000).copy(accuracy = 30f), 11_000, true) { _, _ -> 25.0 }
        assertEquals(0L, stationaryBounce.next.movingMs)
        assertNull(stationaryBounce.point)
        // Genuine movement >= 30m & moving == true saves smoothly
        val moved = captureStep(stationaryBounce.next, fix(21_000), 21_000, true) { _, _ -> 35.0 }
        assertEquals(10_000L, moved.next.movingMs)
        assertNotNull(moved.point)
        // High-accuracy-noise (40m) requires >= 50m (1.25 * 40m) before saving next point
        val noisySmall = captureStep(moved.next, fix(31_000).copy(accuracy = 40f), 31_000, true) { _, _ -> 42.0 }
        assertNull(noisySmall.point)
        val noisyMoved = captureStep(noisySmall.next, fix(41_000).copy(accuracy = 40f), 41_000, true) { _, _ -> 55.0 }
        assertNotNull(noisyMoved.point)
    }

    @Test fun noisyAccuracyFixIsIgnoredWithoutBreakingSegment() {
        val a = captureStep(CaptureState(), fix(1_000), 1_000, true) { _, _ -> 0.0 }
        val noisy = captureStep(a.next, fix(6_000).copy(accuracy = 65f), 6_000, true) { _, _ -> 40.0 }
        assertNull(noisy.point)
        assertNull(noisy.accepted)
        assertEquals(a.next, noisy.next)
        val b = captureStep(noisy.next, fix(11_000), 11_000, true) { _, _ -> 50.0 }
        assertEquals(a.next.segment, b.next.segment)
        assertEquals(10_000L, b.next.activeMs)
        assertEquals(10_000L, b.next.movingMs)
        assertNotNull(b.point)
    }

    @Test fun urbanAccuracyUpTo50mIsAccepted() {
        val a = captureStep(CaptureState(), fix(1_000).copy(accuracy = 45f), 1_000, true) { _, _ -> 0.0 }
        val b = captureStep(a.next, fix(11_000).copy(accuracy = 50f), 11_000, true) { _, _ -> 60.0 }
        assertEquals(a.next.segment, b.next.segment)
        assertEquals(10_000L, b.next.activeMs)
        assertEquals(10_000L, b.next.movingMs)
    }

    @Test fun slowCityTrafficWithDopplerSpeedCountsAsMoving() {
        val a = captureStep(CaptureState(), fix(1_000).copy(accuracy = 30f), 1_000, true) { _, _ -> 0.0 }
        // 15 km/h (~4.2 m/s) over 5s = 21m with 30m urban accuracy
        val b = captureStep(a.next, fix(6_000).copy(accuracy = 30f, speedMps = 4.2f), 6_000, true) { _, _ -> 21.0 }
        assertEquals(5_000L, b.next.movingMs)
        assertEquals(true, b.accepted?.moving)
    }

    @Test fun teleportSpikeDoesNotCorruptSegment() {
        val a = captureStep(CaptureState(), fix(1_000), 1_000, true) { _, _ -> 0.0 }
        val spike = captureStep(a.next, fix(6_000), 6_000, true) { _, _ -> 800.0 }
        assertNull(spike.point)
        assertEquals(a.next, spike.next)
        val recovered = captureStep(spike.next, fix(11_000), 11_000, true) { _, _ -> 45.0 }
        assertEquals(a.next.segment, recovered.next.segment)
        assertEquals(10_000L, recovered.next.movingMs)
    }

    @Test fun gapUpTo90sSplitsCleanlyIntoFatigueRows() {
        val a = captureStep(CaptureState(), fix(1_000), 1_000, true) { _, _ -> 0.0 }
        val b = captureStep(a.next, fix(71_000), 71_000, true) { _, _ -> 300.0 }
        assertEquals(a.next.segment, b.next.segment)
        assertEquals(70_000L, b.next.movingMs)
        val rows = fatigueCaptureRows(b.accepted!!, "gen-1")
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.endWall - it.startWall in 1L..45_000L })
        assertEquals(70_000L, recordedRideMillis(rows, 0, 500_000))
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
