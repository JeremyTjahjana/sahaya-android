package id.sahaya.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class BmkgParserTest {
    private val now=Instant.parse("2026-11-22T23:30:00Z")
    private fun body()=InstrumentationRegistry.getInstrumentation().context.assets.open("bmkg-forecast-synthetic.json").bufferedReader().use { it.readText() }
    @Test fun optionalHumidityDoesNotBreakForecastCard() {
        val missing=parseBmkgWeather(body(),now)
        val valid=parseBmkgWeather(body().replace("\"t\":30","\"t\":30,\"hu\":65"),now)
        assertEquals(missing.forecastSlots.size,valid.forecastSlots.size)
        assertTrue(valid.forecastSlots.any { it.hu==65.0 })
        val invalid=parseBmkgWeather(body().replace("\"t\":30","\"t\":30,\"hu\":101"),now)
        assertTrue(invalid.forecastSlots.all { it.hu==null })
    }
    @Test fun futureSlotIsNotCurrent() {
        val parsed=parseBmkgWeather(body(),now)
        assertNull(parsed.current)
        assertEquals(3,parsed.following.size)
    }
    @Test fun afternoonForecastSurvivesHomeLimit() {
        val parsed=parseBmkgWeather(body(),now)
        assertTrue(parsed.forecastSlots.size>parsed.following.size)
        val shift=ShiftWindow(Instant.parse("2026-11-23T00:00:00Z"),Instant.parse("2026-11-23T10:00:00Z"))
        assertEquals(Instant.parse("2026-11-23T08:00:00Z"),prepAdvice(shift,now,parsed.forecastSlots).rainAt)
    }
    @Test fun malformedTemperatureAndFutureIssueAreRejected() {
        assertTrue(runCatching { parseBmkgWeather(body().replace("\"t\":30","\"t\":99"),now) }.isFailure)
        assertTrue(runCatching { parseBmkgWeather(body().replace("2026-11-22T18:00:00+00:00","2026-11-24T18:00:00+00:00"),now) }.isFailure)
    }
    @Test fun realUtcOffsetIsParsed() {
        assertEquals(Instant.parse("2026-11-22T18:00:00Z"),parseBmkgWeather(body(),now).forecastSlots.first().issuedAt)
    }
}
