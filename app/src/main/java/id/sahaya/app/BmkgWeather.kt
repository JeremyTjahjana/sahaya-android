package id.sahaya.app
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

internal fun parseBmkgWeather(body: String, now: Instant): BmkgWeatherView {
    fun utc(value: String): Instant {
        val normalized=value.replace(' ','T')
        return runCatching { java.time.OffsetDateTime.parse(normalized).toInstant() }
            .getOrElse { LocalDateTime.parse(normalized).toInstant(ZoneOffset.UTC) }
    }
    val days = JSONObject(body).getJSONArray("data").getJSONObject(0).getJSONArray("cuaca")
    val rows = buildList<Pair<BmkgSlot, Instant?>> {
        for (d in 0 until days.length()) {
            val row = days.getJSONArray(d)
            for (p in 0 until row.length()) {
                val e = row.getJSONObject(p)
                val slot = BmkgSlot(utc(e.getString("utc_datetime")), e.getInt("t"), e.getString("weather_desc"))
                require(slot.celsius in -80..65 && slot.label.isNotBlank()) { "BMKG_SCHEMA" }
                val issue = e.optString("analysis_date").takeIf { it.isNotBlank() }?.let(::utc)
                require(issue == null || issue <= now.plusSeconds(600)) { "BMKG_TIME" }
                add(slot.copy(issuedAt = issue, hu = e.optDouble("hu", Double.NaN).takeIf { it.isFinite() && it in 0.0..100.0 }) to issue)
            }
        }
    }.groupBy { it.first.at }.values.map { group -> group.maxBy { it.second ?: Instant.MIN } }.sortedBy { it.first.at }
    require(rows.isNotEmpty()) { "BMKG_EMPTY" }
    val current = rows.lastOrNull { (s, _) -> s.at <= now && now < s.at.plusSeconds(10_800) }
    val next = rows.filter { it.first.at > now }.take(3)
    return BmkgWeatherView(current?.second ?: next.firstOrNull()?.second,
        current?.first, next.map { it.first }, rows.take(64).map { it.first })
}
