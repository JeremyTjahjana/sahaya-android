package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test

class RecordedRideMillisTest {
    private fun row(a: Long, b: Long, moving: Boolean = true, generation: String = "a") =
        FatigueCaptureInterval(a, b, moving, generation)

    @Test fun clipsAndUnionsMovementButDoesNotFillGaps() {
        assertEquals(30_000L, recordedRideMillis(listOf(row(31_000, 60_000), row(-5_000, 10_000),
            row(7_000, 20_000, generation = "b"), row(0, 10_000), row(20_000, 31_000, false)), 0, 41_000))
    }

    @Test fun stationaryIsZeroButMissingIsUnknown() {
        assertNull(recordedRideMillis(listOf(row(0, 1000), row(1200, 1200)), 1000, 5000))
        assertEquals(0L, recordedRideMillis(listOf(row(0, 1100, false)), 1000, 5000))
    }

    @Test fun fiveHoursOfValidFixesYieldOnlyThirtyMinutesOfRiding() {
        val rows = mutableListOf<FatigueCaptureInterval>()
        var state = CaptureState()
        var meters = 0.0
        for (t in 0L..18_000_000L step 10_000L) {
            if (t > 16_200_000) meters += 100.0
            val fix = TripFix(t, t, 0.0, meters / 100_000, 5f, "2026-11-25")
            val step = captureStep(state, fix, t, true) { a, b -> (b.lon - a.lon) * 100_000 }
            step.accepted?.let { rows.add(row(it.startWall, it.endWall, it.moving)) }
            state = step.next
        }
        assertEquals(18_000.0, meters, 0.0)
        assertEquals(18_000_000L, state.activeMs)
        assertEquals(1_800_000L, recordedRideMillis(rows, 0, 86_400_000))
    }
}
