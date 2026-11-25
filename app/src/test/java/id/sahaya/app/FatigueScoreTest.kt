package id.sahaya.app

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class FatigueScoreTest {
    private fun at(hhmm: String) = LocalDateTime.parse("2026-11-23T$hhmm").atZone(FATIGUE_WIB).toInstant()
    private fun span(a: String, b: String) = FatigueSpan(at(a), at(b))
    private fun dimas(time: String) = FatigueInput(
        at = at(time), asleep = listOf(span("00:00", "05:30")), wokeAt = at("05:30"),
        rides = listOf(span("06:30", "08:00"), span("10:30", "12:00"), span("12:00", "12:45"),
            span("13:30", "14:30"), span("16:45", "18:00")),
        breaks = listOf(FatigueBreak("jeda-1", span("13:00", "13:30"), at("13:30"))),
        weather = listOf(FatigueWeather(span("06:00", "09:00"), 25.0, 85.0),
            FatigueWeather(span("09:00", "12:00"), 28.0, 70.0),
            FatigueWeather(span("12:00", "15:00"), 32.0, 65.0),
            FatigueWeather(span("15:00", "18:00"), 27.0, 80.0))
    )
    @Test fun produces46FromDimas() {
        val points = listOf("06:30" to 15, "09:00" to 24, "12:00" to 29, "13:00" to 35,
            "13:30" to 31, "15:00" to 47, "18:00" to 46)
        for ((time, score) in points) assertEquals(time, score, fatigueScore(dimas(time)).parts.score)
        val final = fatigueScore(dimas("18:00"))
        assertEquals(360.0, final.rideMinutes!!, 0.0001)
        assertEquals(105.0, final.hotMinutes!!, 0.0001)
        assertEquals(46.28044, final.parts.total!!, 0.001)
        assertEquals(35, fatigueScore(dimas("13:30").copy(breaks = emptyList())).parts.score)
    }
    @Test fun doesNotZeroMissing() {
        val input = dimas("18:00")
        assertNull(fatigueScore(input.copy(asleep = null)).parts.score)
        assertNull(fatigueScore(input.copy(rides = null)).parts.score)
        assertNull(fatigueScore(input.copy(weather = input.weather.filterNot { it.span.start == at("12:00") })).parts.score)
        assertEquals(0.0, fatigueScore(input.copy(rides = emptyList(), weather = emptyList())).parts.heat!!, 0.0001)
    }

    @Test fun liveMissingCoverageKeepsMeasuredMinutesButNotHeatOrScore() {
        val input = dimas("18:00")
        val gap = fatigueScore(input.copy(weather = input.weather.filterNot { it.span.start == at("12:00") }))
        assertEquals(setOf(FatigueMissing.WEATHER), gap.missing)
        assertEquals(360.0, gap.rideMinutes!!, 0.0)
        assertNull(gap.hotMinutes)
        assertNull(gap.parts.heat)
        assertNull(gap.parts.score)
        val zero = fatigueScore(input.copy(rides = emptyList(), weather = emptyList()))
        assertEquals(emptySet<FatigueMissing>(), zero.missing)
        assertEquals(0.0, zero.hotMinutes!!, 0.0)
        assertEquals(0.0, zero.recentLoadMinutes!!, 0.0)
        assertNotNull(zero.parts.score)
    }
}
