package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test

class HomeTrackingPolicyTest {
    private val distance: (TripFix, TripFix) -> Double = { a, b -> kotlin.math.abs(a.lon - b.lon) * 1000 }
    private fun fix(t: Long, meters: Double, accuracy: Float = 5f) =
        TripFix(t, t, 0.0, meters / 1000, accuracy, "2026-11-25")
    private fun step(state: HomeGateState, t: Long, meters: Double, accuracy: Float = 5f) =
        homeGateStep(state, fix(t, meters, accuracy), t, meters, distance)

    @Test fun conservativeBoundaryAndTwoOutsideFixes() {
        var state = HomeGateState()
        listOf(80.0, 80.0, 99.0, 101.0, 120.0, 101.0, 120.0).forEachIndexed { i, meters ->
            val result = step(state, i * 10_000L, meters)
            assertFalse(result.record)
            state = result.next
        }
        assertTrue(step(state, 70_000, 150.0).record)
    }

    @Test fun twoOutsideFixesSeedOnlyTheSecondPoint() {
        val first = step(HomeGateState(), 10_000, 120.0)
        val second = step(first.next, 20_000, 150.0)
        assertFalse(first.record)
        assertTrue(second.record)
        val seed = captureStep(CaptureState(), fix(20_000, 150.0), 20_000, true, distance)
        assertNotNull(seed.point)
        assertNull(seed.accepted)
        val stationary = captureStep(seed.next, fix(30_000, 150.0), 30_000, true, distance)
        assertEquals(false, stationary.accepted?.moving)
        assertEquals(0L, stationary.next.movingMs)
    }

    @Test fun arrivalCutsAtFirstInsideAndAllowsSecondDeparture() {
        val outside = step(step(HomeGateState(), 0, 130.0).next, 10_000, 130.0)
        val firstInside = step(outside.next, 20_000, 80.0)
        val secondInside = step(firstInside.next, 30_000, 75.0)
        assertFalse(firstInside.record)
        assertFalse(firstInside.arrived)
        assertTrue(secondInside.arrived)
        assertFalse(secondInside.record)
        val firstExit = step(secondInside.next, 40_000, 140.0)
        assertFalse(firstExit.record)
        assertTrue(step(firstExit.next, 50_000, 170.0).record)
    }

    @Test fun invalidStaleOutOfOrderAndOutlierBreakCandidate() {
        val first = step(HomeGateState(), 10_000, 120.0)
        val invalid = listOf(null, fix(20_000, 140.0, 51f), fix(10_000, 140.0),
            fix(20_000, 800.0), fix(55_001, 140.0))
        invalid.forEach { candidate ->
            val now = if (candidate?.elapsed == 55_001L) 115_002L else 20_000L
            val result = homeGateStep(first.next, candidate, now, 140.0, distance)
            assertFalse(result.record)
            assertFalse(step(result.next, 120_000, 145.0).record)
        }
    }

    @Test fun singleFarBounceOrPoorAccuracyNeverTriggersHomeDeparture() {
        // One bounced fix at 200m must NOT trigger departure (requires 2 consecutive accurate fixes)
        val singleBounce = step(HomeGateState(), 10_000, 200.0, accuracy = 10f)
        assertFalse(singleBounce.record)
        assertEquals(HomeSide.Unknown, singleBounce.next.side)
        // Low-accuracy (40m > 35m) outside fixes must NOT trigger departure
        val noisy1 = step(HomeGateState(), 10_000, 200.0, accuracy = 40f)
        val noisy2 = step(noisy1.next, 20_000, 220.0, accuracy = 40f)
        assertFalse(noisy1.record)
        assertFalse(noisy2.record)
        // Two consecutive accurate fixes (<= 35m) strictly outside 100m DO confirm departure
        val confirmed = step(singleBounce.next, 20_000, 230.0, accuracy = 10f)
        assertTrue(confirmed.record)
        assertEquals(HomeSide.Outside, confirmed.next.side)
    }

    @Test fun stationaryGateBlocksIndoorJitterAndRelocksAfterTenMinutes() {
        var s = StationaryGateState()
        // Initial fix anchors at 0m; bouncing up to 90m stays blocked
        listOf(0.0, 40.0, 85.0, 20.0, 90.0).forEachIndexed { idx, m ->
            val res = stationaryGateStep(s, fix(idx * 10_000L, m, 10f), idx * 10_000L, distance)
            assertFalse(res.allowTracking)
            s = res.next
        }
        // Single bounce to 180m does NOT unlock
        val bounce = stationaryGateStep(s, fix(50_000L, 180.0, 10f), 50_000L, distance)
        assertFalse(bounce.allowTracking)
        // Second consecutive accurate fix beyond 100m unlocks traveling
        val departed = stationaryGateStep(bounce.next, fix(60_000L, 220.0, 10f), 60_000L, distance)
        assertTrue(departed.allowTracking)
        s = departed.next
        // Staying within 100m of 220m for 9m50s stays unlocked
        val at9m50 = stationaryGateStep(s, fix(60_000L + 590_000L, 260.0, 10f), 60_000L + 590_000L, distance)
        assertTrue(at9m50.allowTracking)
        assertFalse(at9m50.lockedNow)
        // At 10 minutes within 100m -> locks back into 100m Stationary Anchor!
        val at10m = stationaryGateStep(at9m50.next, fix(60_000L + STOP_MILLIS, 250.0, 10f), 60_000L + STOP_MILLIS, distance)
        assertFalse(at10m.allowTracking)
        assertTrue(at10m.lockedNow)
        assertTrue(at10m.next.anchored)
        // Needs 2 consecutive accurate fixes > 100m from 220m anchor to track again
        val re1 = stationaryGateStep(at10m.next, fix(700_000L, 360.0, 10f), 700_000L, distance)
        assertFalse(re1.allowTracking)
        val re2 = stationaryGateStep(re1.next, fix(710_000L, 400.0, 10f), 710_000L, distance)
        assertTrue(re2.allowTracking)
    }

    @Test fun confirmedOutsideSurvivesTransientBadFixAndGapWithoutReset() {
        val outside = step(step(HomeGateState(), 0, 130.0).next, 10_000, 130.0)
        assertTrue(outside.record)
        // Transient bad accuracy (80m) must not wipe Outside status
        val noisy = homeGateStep(outside.next, fix(20_000, 500.0, 80f), 20_000, 500.0, distance)
        assertTrue(noisy.record)
        assertEquals(HomeSide.Outside, noisy.next.side)
        // Teleport jump (900m in 5s) must not wipe Outside status
        val jump = homeGateStep(noisy.next, fix(15_000, 1_030.0, 10f), 15_000, 1_030.0, distance)
        assertTrue(jump.record)
        assertEquals(HomeSide.Outside, jump.next.side)
        // Long GPS gap (120s) while still outside resumes recording on the very first valid fix
        val afterGap = step(jump.next, 135_000, 600.0)
        assertTrue(afterGap.record)
        assertEquals(HomeSide.Outside, afterGap.next.side)
    }

    @Test fun elapsedGapNeedsTwoNewFixesAtBoundaryWhenUnconfirmed() {
        val candidate = step(HomeGateState(), 0, 130.0)
        assertFalse(candidate.record)
        val afterGap = step(candidate.next, 100_000, 140.0)
        assertFalse(afterGap.record)
        assertTrue(step(afterGap.next, 110_000, 145.0).record)
    }
    @Test fun eventMustBeFreshOrderedAndFromCurrentRegistration() {
        assertTrue(freshHomeEvent(20_000, 10_000, 15_000, 30_000))
        assertFalse(freshHomeEvent(20_000, 21_000, 0, 30_000))
        assertFalse(freshHomeEvent(20_000, 10_000, 20_000, 30_000))
        assertFalse(freshHomeEvent(20_000, 10_000, 0, 19_999))
        assertFalse(freshHomeEvent(20_000, 10_000, 0, 320_001))
    }
    @Test fun homeEventNeverSkipsAndroidStartPrerequisites() {
        val facts = StartFacts(StartOrigin.HomeEvent, true, false, false, false, false,
            true, true, true, true, false, true, 1000)
        assertEquals(StartDecision.Start, trackingStart(facts))
        assertEquals(StartDecision.Blocked, trackingStart(facts.copy(enabled=false)))
        assertEquals(StartDecision.Blocked, trackingStart(facts.copy(paused=true)))
        assertEquals(StartDecision.Blocked, trackingStart(facts.copy(precise=false)))
        assertEquals(StartDecision.AskForTap, trackingStart(facts.copy(backgroundLocation=false)))
        assertEquals(StartDecision.Blocked, trackingStart(facts.copy(eventAgeMs=HOME_EVENT_MAX_AGE_MS+1)))
    }
}
