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
    fun emergencyContactMessageAndOptionalEmail() {
        val empty = EmergencyContact()
        assertFalse(empty.hasContact)
        assertFalse(empty.isActive)
        val active = EmergencyContact("Siti", "Istri", "siti@contoh.id", enabled = true)
        assertTrue(active.isActive)
        val msg = buildCriticalFatigueMessage("Budi", 94)
        assertTrue(msg.contains("Budi"))
        assertTrue(msg.contains("94/100"))
    }

    @Test
    fun parseOsrmRoadRouteExtractsPointsAndDistance() {
        val json = """{"code":"Ok","routes":[{"distance":4520.5,"geometry":{"type":"LineString","coordinates":[ [106.7905, -6.5950], [106.7950, -6.5960], [106.8071, -6.6012] ]}}]}"""
        val parsed = parseOsrmRouteJson(json)
        assertNotNull(parsed)
        assertTrue(parsed!!.roadFollowed)
        assertTrue(parsed.distanceMeters > 1500.0)
        assertEquals(3, parsed.points.size)
        assertEquals(-6.5950, parsed.points.first().first, 0.0001)
        assertEquals(106.7905, parsed.points.first().second, 0.0001)
    }

    @Test
    fun parseValhallaPolyline6AndNeverDrawsUnresolvedStraightLines() {
        // Encode two Bogor coordinates at precision 1e6: (-6.595038, 106.790555) -> (-6.597629, 106.799568)
        fun encode6(pts: List<Pair<Double, Double>>): String {
            var prevLat = 0; var prevLon = 0
            val sb = StringBuilder()
            fun emit(v: Int) {
                var n = if (v < 0) (v shl 1).inv() else (v shl 1)
                while (n >= 0x20) { sb.append(((0x20 or (n and 0x1f)) + 63).toChar()); n = n ushr 5 }
                sb.append((n + 63).toChar())
            }
            pts.forEach { (la, lo) ->
                val il = kotlin.math.round(la * 1_000_000.0).toInt()
                val io = kotlin.math.round(lo * 1_000_000.0).toInt()
                emit(il - prevLat); emit(io - prevLon)
                prevLat = il; prevLon = io
            }
            return sb.toString()
        }
        val expected = listOf(-6.595038 to 106.790555, -6.597629 to 106.799568)
        val encoded = encode6(expected).replace("\\", "\\\\").replace("\"", "\\\"")
        val json = """{"trip":{"legs":[{"shape":"$encoded"}]}}"""
        val parsed = parseValhallaRouteJson(json)
        assertNotNull(parsed)
        assertTrue(parsed!!.roadFollowed)
        assertEquals(2, parsed.points.size)
        assertEquals(-6.595038, parsed.points[0].first, 0.00001)
        assertEquals(106.799568, parsed.points[1].second, 0.00001)

        // DevFatigueState must NEVER fall back to straight lines when road route is unresolved
        DevFatigueState.enabled = true
        DevFatigueState.syntheticTrackEnabled = true
        DevFatigueState.waypoints = DEFAULT_BOGOR_WAYPOINTS
        DevFatigueState.applySolvedRoute(roadRouteCacheKey(DEFAULT_BOGOR_WAYPOINTS), RoadRouteResult(emptyList(), 0.0, false))
        assertTrue(DevFatigueState.syntheticLines().isEmpty())
        assertTrue(DevFatigueState.routeFailed)
        DevFatigueState.enabled = false
    }

    @Test
    fun driverRecommendationsFocusOnHydrationMlAndTomorrowStart() {
        val at = LocalDate.of(2026, 11, 26).atTime(18, 0).atZone(FATIGUE_WIB).toInstant()
        val high = fatigueResultFromFeatures(at, 240.0, 1080.0, 0.0, 260.0, 120.0, 8.0, 105.0, sleepDebtHours = 6.0)
        val ml = estimateHydrationMl(260.0, 105.0)
        assertEquals(3100, ml)
        val tips = buildDriverRecommendations(high, 260.0, restMinutes = 0, pm25 = 42.0)
        assertEquals(2, tips.size)
        assertTrue(tips[0].second.contains("3,1 L") && tips[0].second.contains("3.100 ml"))
        assertTrue(tips[1].second.contains("waktu mulai besok", ignoreCase = true))
    }

    @Test
    fun healthConnectSleepWithoutStagesIsAcceptedFor24hAnd7d() {
        val at = LocalDate.of(2026, 11, 26).atTime(18, 0).atZone(FATIGUE_WIB).toInstant()
        val todaySleep = FatigueSleepSession(
            FatigueSpan(
                LocalDate.of(2026, 11, 25).atTime(23, 30).atZone(FATIGUE_WIB).toInstant(),
                LocalDate.of(2026, 11, 26).atTime(5, 30).atZone(FATIGUE_WIB).toInstant(),
            ),
            stages = emptyList(),
        )
        val prevSleep = FatigueSleepSession(
            FatigueSpan(
                LocalDate.of(2026, 11, 24).atTime(23, 0).atZone(FATIGUE_WIB).toInstant(),
                LocalDate.of(2026, 11, 25).atTime(4, 0).atZone(FATIGUE_WIB).toInstant(),
            ),
            stages = emptyList(),
        )
        val normalized = normalizeFatigueSleep(listOf(prevSleep, todaySleep), at)
        assertNotNull(normalized.asleep)
        assertEquals(360.0, normalized.asleep!!.sumOf { it.minutes }, 0.1)
        assertEquals(todaySleep.span.end, normalized.wokeAt)
        assertEquals(1, normalized.priorSleepMinutesByDay.size)
        assertEquals(300.0, normalized.priorSleepMinutesByDay.first(), 0.1)
    }

    @Test
    fun bogorForecastAreaCoversWideBogorAndOpenMeteoHeatParses() {
        // IPB Dramaga (~8.5 km from Bogor center)
        assertTrue(fatigueInForecastArea(-6.5596, 106.7261, 15f))
        val sampleJson = """{"hourly":{"time":["2026-11-26T12:00","2026-11-26T13:00"],"temperature_2m":[32.4,33.1],"relative_humidity_2m":[68,65]}}"""
        val slots = parseBogorHourlyHeatHistory(sampleJson)
        assertEquals(2, slots.size)
        assertEquals(32.4, slots[0].celsius, 0.01)
        assertEquals(68.0, slots[0].rh, 0.01)
    }
}
