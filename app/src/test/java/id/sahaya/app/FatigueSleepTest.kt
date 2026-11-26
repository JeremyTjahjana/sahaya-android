package id.sahaya.app

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class FatigueSleepTest {
    private val at = Instant.parse("2026-11-24T10:00:00Z")
    private fun span(a: Long, b: Long) = FatigueSpan(at.minusSeconds(a * 60), at.minusSeconds(b * 60))
    @Test fun separatesAwakeTimeAndNapFromMainSleep() {
        val main = span(920, 620)
        val nap = span(150, 120)
        val data = normalizeFatigueSleep(listOf(
            FatigueSleepSession(main, listOf(FatigueSleepStage(span(920, 660), true), FatigueSleepStage(span(660, 620), false))),
            FatigueSleepSession(nap, listOf(FatigueSleepStage(nap, true)))
        ), at)
        assertEquals(290.0, data.asleep!!.sumOf { it.minutes }, 0.001)
        assertEquals(main.end, data.wokeAt)
    }
    @Test fun unstagedSessionUsesSpanAndAmbiguousOverlapStaysNull() {
        val main = span(900, 600)
        assertEquals(300.0, normalizeFatigueSleep(listOf(FatigueSleepSession(main, emptyList())), at).asleep!!.sumOf { it.minutes }, 0.001)
        assertNull(normalizeFatigueSleep(listOf(FatigueSleepSession(main, listOf(
            FatigueSleepStage(main, true), FatigueSleepStage(span(800, 700), false)
        ))), at).asleep)
    }
}
