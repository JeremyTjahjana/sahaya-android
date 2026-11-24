package id.sahaya.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

internal data class FatigueForecast(val slot: FatigueWeather, val issuedAt: Instant, val fetchedAt: Instant)
internal fun fatigueWeatherCoverage(records: List<FatigueForecast>, window: FatigueSpan, inPilot: Boolean): List<FatigueWeather> {
    if (!inPilot) return emptyList()
    val eligible = records.filter { it.issuedAt <= it.fetchedAt }
    val edges = (listOf(window.start, window.end) + eligible.flatMap {
        listOf(it.slot.span.start, it.slot.span.end, it.issuedAt, it.fetchedAt, it.issuedAt.plusSeconds(18 * 3600))
    }).filter { it >= window.start && it <= window.end }.distinct().sorted()
    return edges.zipWithNext().mapNotNull { (start, end) ->
        val latest = eligible.filter { it.slot.span.start <= start && end <= it.slot.span.end &&
            it.issuedAt <= start && it.fetchedAt <= start && end <= it.issuedAt.plusSeconds(18 * 3600) }
            .maxWithOrNull(compareBy<FatigueForecast> { it.issuedAt }.thenBy { it.fetchedAt }) ?: return@mapNotNull null
        FatigueWeather(FatigueSpan(start, end), latest.slot.celsius, latest.slot.rh)
    }
}
internal object FatigueWeatherArchive {
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "fatigue-weather-v0.json"))
    fun read(context: Context): List<FatigueForecast> = runCatching {
        val json = JSONObject(file(context).readFully().toString(Charsets.UTF_8))
        require(json.getInt("version") == FATIGUE_VERSION && json.getString("region") == BMKG_REGION)
        val rows = json.getJSONArray("slots")
        require(rows.length() <= 20_000)
        List(rows.length()) { i ->
            val r = rows.getJSONObject(i)
            val start = Instant.parse(r.getString("from"))
            FatigueForecast(FatigueWeather(FatigueSpan(start, start.plusSeconds(10800)), r.getDouble("t"), r.getDouble("rh")),
                Instant.parse(r.getString("issue")), Instant.parse(r.getString("fetch")))
        }
    }.getOrDefault(emptyList())
    // Called only under WeatherRepository's existing fetch mutex; it never fetches or stores coordinates.
    fun append(context: Context, slots: List<BmkgSlot>, fetchedAt: Instant) {
        val cutoff = fetchedAt.atZone(FATIGUE_WIB).toLocalDate().minusDays(7).atStartOfDay(FATIGUE_WIB).toInstant()
        val added = slots.mapNotNull { s ->
            val rh = s.hu ?: return@mapNotNull null
            val issue = s.issuedAt?.takeIf { it <= fetchedAt } ?: return@mapNotNull null
            FatigueForecast(FatigueWeather(FatigueSpan(s.at, s.at.plusSeconds(10800)), s.celsius.toDouble(), rh), issue, fetchedAt)
        }
        val records = (read(context) + added).filter { it.slot.span.end > cutoff && it.fetchedAt >= cutoff && it.fetchedAt <= fetchedAt }
            .distinct().takeLast(20_000)
        val json = JSONObject().put("version", FATIGUE_VERSION).put("region", BMKG_REGION).put("slots", JSONArray(records.map { r ->
            JSONObject().put("from", r.slot.span.start.toString()).put("t", r.slot.celsius).put("rh", r.slot.rh)
                .put("issue", r.issuedAt.toString()).put("fetch", r.fetchedAt.toString())
        }))
        val target = file(context); val stream = target.startWrite()
        try { stream.write(json.toString().toByteArray()); target.finishWrite(stream) }
        catch (error: Exception) { target.failWrite(stream); throw error }
    }
}
