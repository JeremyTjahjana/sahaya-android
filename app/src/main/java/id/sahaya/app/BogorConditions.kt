package id.sahaya.app

import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val BMKG_AIR_PAGE = "https://bmkg.airmon.or.id/index.html"
private const val FUEL_PAGE = "https://hargabensin.id/?r=Jawa+Barat"
private const val PALEDANG_FORECAST = "https://api.bmkg.go.id/publik/prakiraan-cuaca?adm4=32.71.03.1002"

internal data class WeatherPeriod(val time: LocalDateTime, val temperature: Int, val description: String)
internal data class BogorWeather(val selected: WeatherPeriod, val upcoming: List<WeatherPeriod>)

private suspend fun readConditionsPage(url: String): String = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

internal suspend fun loadBogorWeather(): BogorWeather {
    val payload = JSONObject(readConditionsPage(PALEDANG_FORECAST))
    val days = payload.getJSONArray("data").getJSONObject(0).getJSONArray("cuaca")
    val forecast = buildList {
        for (dayIndex in 0 until days.length()) {
            val day = days.getJSONArray(dayIndex)
            for (periodIndex in 0 until day.length()) {
                val period = day.getJSONObject(periodIndex)
                add(WeatherPeriod(
                    LocalDateTime.parse(period.getString("local_datetime").replace(' ', 'T')),
                    period.getInt("t"),
                    period.getString("weather_desc")
                ))
            }
        }
    }.distinctBy { it.time }.sortedBy { it.time }
    val now = LocalDateTime.now(ZoneId.of("Asia/Jakarta"))
    val selected = forecast.lastOrNull { it.time <= now }?.takeIf { now < it.time.plusHours(3) }
        ?: forecast.firstOrNull { it.time > now }
        ?: error("Prakiraan BMKG terbaru belum tersedia")
    return BogorWeather(selected, forecast.filter { it.time > selected.time }.take(4))
}

internal data class AirReading(val pm25: Double, val measuredAt: LocalDateTime)

internal suspend fun loadAirReading(): AirReading {
    val html = readConditionsPage(BMKG_AIR_PAGE)
    // AirMonitor publishes the reading in the station page. Treat a markup change as unavailable data.
    val section = html.substringAfter("<!-- pm25 -->", "").substringBefore("<!-- pm10 -->")
    val table = section.substringBefore("</table>")
    val pm25 = Regex("""<td\b[^>]*class="k[1-5]"[^>]*>\s*(\d+(?:\.\d+)?)\s*</td>""")
        .find(table)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it.isFinite() }
        ?: error("Angka PM2.5 tidak ditemukan")
    val time = Regex("""Calculation based on data within (\d{4} [A-Za-z]{3} \d{1,2} \d{2}:\d{2})""")
        .find(section)?.groupValues?.get(1) ?: error("Waktu pengukuran tidak ditemukan")
    return AirReading(pm25, LocalDateTime.parse(time, DateTimeFormatter.ofPattern("uuuu MMM d HH:mm", Locale.ENGLISH)))
}

internal data class FuelPrice(val brand: String, val product: String, val rupiah: Int)
internal data class FuelPrices(val updated: LocalDate, val prices: List<FuelPrice>)

internal suspend fun loadWestJavaFuelPrices(): FuelPrices {
    val html = readConditionsPage(FUEL_PAGE)
    // The site's price widget reads this embedded JSON and the last value in each price series.
    val embedded = Regex("""<script\b[^>]*id="hb-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
        .find(html)?.groupValues?.get(1) ?: error("Data HargaBensin tidak ditemukan")
    val data = JSONObject(embedded)
    val brands = data.getJSONObject("brandLabel")
    val series = data.getJSONObject("series")
    val prices = series.keys().asSequence().mapNotNull { key ->
        val parts = key.split('|')
        if (parts.size != 3 || parts[1] != "Jawa Barat") return@mapNotNull null
        val values = series.getJSONObject(key).getJSONArray("prices")
        val amount = values.optInt(values.length() - 1, 0)
        if (amount <= 0) return@mapNotNull null
        FuelPrice(brands.optString(parts[0], parts[0]), parts[2], amount)
    }.sortedWith(compareBy<FuelPrice> { it.brand }.thenBy { it.product }).toList()
    check(prices.isNotEmpty()) { "Harga untuk Jawa Barat tidak ditemukan" }
    return FuelPrices(LocalDate.parse(data.getString("updatedISO")), prices)
}

internal enum class Pm25Band(val limit: Double, val range: String, val category: String, val status: String, val advice: String) {
    Good(15.5, "0–15,5", "Baik", "Bersih", "Aktivitas luar seperti biasa."),
    Moderate(55.4, "15,6–55,4", "Sedang", "Waspada", "Jika sensitif, batasi aktivitas luar dan pakai N95 saat perlu keluar."),
    Unhealthy(150.4, "55,5–150,4", "Tidak sehat", "Kotor", "Kurangi aktivitas luar. Pakai N95 saat di luar."),
    VeryUnhealthy(250.4, "150,5–250,4", "Sangat tidak sehat", "Kotor", "Hindari aktivitas luar. Pakai N95 jika harus keluar."),
    Hazardous(Double.POSITIVE_INFINITY, "Di atas 250,4", "Berbahaya", "Kotor", "Tetap di dalam ruangan. Jika terpaksa keluar, pakai N95.")
}

internal fun pm25Band(pm25: Double): Pm25Band = Pm25Band.entries.first { pm25 <= it.limit }
