package id.sahaya.app
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
class FatigueWeatherTest {
    private val start=Instant.parse("2026-11-24T05:00:00Z")
    private val window=FatigueSpan(start,start.plusSeconds(10800))
    private fun record(issue: Long, fetch: Long, temperature: Double) = FatigueForecast(
        FatigueWeather(window,temperature,65.0),start.plusSeconds(issue),start.plusSeconds(fetch))
    @Test fun doesNotBackfillUnobservedSlots() {
        val rows=fatigueWeatherCoverage(listOf(record(-3600,1800,32.0)),window,true)
        assertEquals(start.plusSeconds(1800),rows.single().span.start)
        assertTrue(fatigueWeatherCoverage(listOf(record(-3600,0,32.0)),window,false).isEmpty())
    }
    @Test fun revisionUsesIssueThenFetchAndExpires() {
        val rows=fatigueWeatherCoverage(listOf(record(-3600,0,27.0),record(0,1800,32.0),record(-7200,3600,24.0)),window,true)
        assertEquals(listOf(27.0,32.0,32.0),rows.map { it.celsius })
        assertTrue(fatigueWeatherCoverage(listOf(record(-18*3600,0,32.0)),window,true).isEmpty())
    }
}
