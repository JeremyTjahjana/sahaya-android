package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class Sahaya054Test {

    @Test
    fun weatherVisualClassifiesThunderstormBeforeRain() {
        assertEquals(WeatherVisualKind.Thunderstorm, classifyWeatherVisual("Hujan petir"))
        assertEquals(WeatherVisualKind.Thunderstorm, classifyWeatherVisual("Badai Petir"))
        assertEquals(WeatherVisualKind.Rain, classifyWeatherVisual("Hujan ringan"))
        assertEquals(WeatherVisualKind.Rain, classifyWeatherVisual("Gerimis"))
        assertEquals(WeatherVisualKind.PartlyCloudy, classifyWeatherVisual("Cerah berawan"))
        assertEquals(WeatherVisualKind.Cloudy, classifyWeatherVisual("Berawan"))
        assertEquals(WeatherVisualKind.Clear, classifyWeatherVisual("Cerah"))
        assertEquals(WeatherVisualKind.Fog, classifyWeatherVisual("Kabut"))
    }

    @Test
    fun fatigueRecordedActivityPreservesMovingMinutesAcrossGpsGaps() {
        val base = Instant.parse("2026-11-26T03:00:00Z")
        val rows = listOf(
            FatigueCaptureInterval(base.toEpochMilli(), base.plusSeconds(600).toEpochMilli(), moving = true, generation = "gen1", inPilot = true),
            // 2-minute GPS gap in the same session
            FatigueCaptureInterval(base.plusSeconds(720).toEpochMilli(), base.plusSeconds(1320).toEpochMilli(), moving = true, generation = "gen1", inPilot = true),
        )
        val activity = fatigueRecordedActivity(rows, base.plusSeconds(1800))
        assertTrue(activity.hasGap)
        assertNotNull(activity.rides)
        assertEquals(20.0, activity.recordedMinutes, 0.01)
        assertEquals(20.0, activity.rides!!.sumOf { it.minutes }, 0.01)
    }

    @Test
    fun cumulativeSleepDebtAddsPointsOverSevenDays() {
        val at = LocalDate.of(2026, 11, 26).atTime(18, 0).atZone(FATIGUE_WIB).toInstant()
        val noDebt = fatigueResultFromFeatures(at, 420.0, 720.0, 0.0, 60.0, 60.0, 0.0, 0.0, sleepDebtHours = 0.0)
        // 6 prior days of 5 hours sleep each => 6 * 2h = 12h debt => caps at +15 points
        val debtHours = fatigueCumulativeSleepDebtHours(List(6) { 300.0 })
        assertEquals(12.0, debtHours, 0.01)
        val withDebt = fatigueResultFromFeatures(at, 420.0, 720.0, 0.0, 60.0, 60.0, 0.0, 0.0, sleepDebtHours = debtHours)
        assertEquals(0.0, noDebt.parts.sleepDebt, 0.01)
        assertEquals(15.0, withDebt.parts.sleepDebt, 0.01)
        assertEquals((noDebt.parts.score ?: 0) + 15, withDebt.parts.score)
    }

    @Test
    fun restClockFormatsWithSpaces() {
        assertEquals("03 : 02 : 18", formatRestClock((3 * 3600L + 2 * 60L + 18L) * 1000L))
    }

    @Test
    fun emergencyContactPhoneNormalizationAndMessage() {
        assertEquals("628123456789", normalizeWhatsAppPhone("0812-3456-789"))
        assertEquals("628123456789", normalizeWhatsAppPhone("+62 812 3456 789"))
        val msg = buildCriticalFatigueMessage("Budi", 94)
        assertTrue(msg.contains("Budi"))
        assertTrue(msg.contains("94/100"))
    }
}
