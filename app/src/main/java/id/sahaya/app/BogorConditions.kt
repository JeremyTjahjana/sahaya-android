package id.sahaya.app

import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val FUEL_PAGE = "https://hargabensin.id/?r=Jawa+Barat"

internal data class WeatherPeriod(val time: LocalDateTime, val temperature: Int, val description: String)
internal data class BogorWeather(val selected: WeatherPeriod?, val upcoming: List<WeatherPeriod>,
    val slots: List<BmkgSlot>, val issuedAt: java.time.Instant?, val fetchedAt: java.time.Instant, val refreshFailed: Boolean = false)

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

internal suspend fun loadBogorWeather(context: android.content.Context, manual: Boolean=false): BogorWeather = WeatherRepository.load(context,manual)

internal fun wmoWeatherDescription(code: Int): String = when (code) {
    0 -> "Cerah"
    1, 2 -> "Cerah berawan"
    3 -> "Berawan"
    45, 48 -> "Berkabut"
    51, 53, 55, 56, 57 -> "Gerimis"
    61, 80 -> "Hujan ringan"
    63, 81 -> "Hujan sedang"
    65, 66, 67, 82 -> "Hujan lebat"
    95, 96, 99 -> "Hujan petir"
    else -> "Berawan"
}

internal fun buildHourlyForecast(
    times: List<String>,
    temps: List<Double>,
    codes: List<Int>,
    now: LocalDateTime = LocalDateTime.now(TRIP_ZONE),
): List<WeatherPeriod> {
    val floorNow = now.withMinute(0).withSecond(0).withNano(0)
    val result = mutableListOf<WeatherPeriod>()
    for (i in 0 until minOf(times.size, temps.size, codes.size)) {
        val t = runCatching { LocalDateTime.parse(times[i]) }.getOrNull() ?: continue
        if (t.isBefore(floorNow)) continue
        val temp = temps[i]
        if (!temp.isFinite()) continue
        result += WeatherPeriod(t, kotlin.math.round(temp).toInt(), wmoWeatherDescription(codes[i]))
        if (result.size >= 24) break
    }
    return result
}

internal fun parseHourlyForecastJson(body: String, now: LocalDateTime = LocalDateTime.now(TRIP_ZONE)): List<WeatherPeriod> {
    val hourly = JSONObject(body).getJSONObject("hourly")
    val timesArr = hourly.getJSONArray("time")
    val tempsArr = hourly.getJSONArray("temperature_2m")
    val codesArr = hourly.getJSONArray("weather_code")
    val count = minOf(timesArr.length(), tempsArr.length(), codesArr.length())
    val times = List(count) { timesArr.getString(it) }
    val temps = List(count) { tempsArr.optDouble(it, Double.NaN) }
    val codes = List(count) { codesArr.optInt(it, 3) }
    return buildHourlyForecast(times, temps, codes, now)
}

internal suspend fun loadHourlyBogorForecast(): List<WeatherPeriod> = withContext(Dispatchers.IO) {
    val u = "https://api.open-meteo.com/v1/forecast?latitude=-6.5971&longitude=106.8060&hourly=temperature_2m,weather_code&timezone=Asia%2FJakarta&forecast_days=2"
    val connection = URL(u).openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        check(connection.responseCode == 200)
        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        parseHourlyForecastJson(body)
    } finally {
        connection.disconnect()
    }
}

private var cachedHeatHistory: Pair<Long, List<FatigueWeather>>? = null

internal fun parseBogorHourlyHeatHistory(body: String): List<FatigueWeather> {
    val timeBlock = Regex("\"time\"\\s*:\\s*\\[([^\\]]+)\\]").find(body)?.groupValues?.getOrNull(1) ?: return emptyList()
    val tempBlock = Regex("\"temperature_2m\"\\s*:\\s*\\[([^\\]]+)\\]").find(body)?.groupValues?.getOrNull(1) ?: return emptyList()
    val rhBlock = Regex("\"relative_humidity_2m\"\\s*:\\s*\\[([^\\]]+)\\]").find(body)?.groupValues?.getOrNull(1) ?: return emptyList()
    val times = Regex("\"([^\"]+)\"").findAll(timeBlock).map { it.groupValues[1] }.toList()
    val temps = tempBlock.split(',').map { it.trim().toDoubleOrNull() }
    val rhs = rhBlock.split(',').map { it.trim().toDoubleOrNull() }
    val count = minOf(times.size, temps.size, rhs.size)
    return buildList {
        for (i in 0 until count) {
            val t = runCatching { LocalDateTime.parse(times[i]).atZone(FATIGUE_WIB).toInstant() }.getOrNull() ?: continue
            val temp = temps[i]?.takeIf { it.isFinite() && it in -80.0..65.0 } ?: continue
            val rh = rhs[i]?.takeIf { it.isFinite() && it in 0.0..100.0 } ?: continue
            add(FatigueWeather(FatigueSpan(t, t.plusSeconds(3600)), temp, rh))
        }
    }.sortedBy { it.span.start }
}

internal suspend fun loadBogorHourlyHeatHistory(): List<FatigueWeather> {
    val nowMs = System.currentTimeMillis()
    cachedHeatHistory?.let { (ts, list) -> if (nowMs - ts in 0L..1_800_000L && list.isNotEmpty()) return list }
    return withContext(Dispatchers.IO) {
        val u = "https://api.open-meteo.com/v1/forecast?latitude=-6.5971&longitude=106.8060&hourly=temperature_2m,relative_humidity_2m&timezone=Asia%2FJakarta&past_days=1&forecast_days=1"
        val connection = URL(u).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            if (connection.responseCode != 200) return@withContext emptyList()
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseBogorHourlyHeatHistory(body).also { parsed ->
                if (parsed.isNotEmpty()) cachedHeatHistory = nowMs to parsed
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            connection.disconnect()
        }
    }
}

internal data class AirReading(val pm25: Double)

internal enum class AirBand(val label: String, val range: String, val advice: String) {
    Clean("Udara bersih", "≤15,5", "Paparan partikel lebih rendah, bukan berarti bebas polusi."),
    Fair("Udara kurang bersih", ">15,5 hingga 55,4", "Kurangi paparan bila bisa. Masker kain atau bedah biasa tidak andal untuk menyaring PM2.5."),
    Dirty("Udara kotor", ">55,4", "Batasi waktu di luar. Bila harus berkendara, gunakan respirator N95 atau KN95 sesuai standar yang menutup rapat hidung dan mulut.");
}

// Display bands for the hourly estimate; not an official 24-hour ISPU calculation.
internal fun airBand(pm25: Double): AirBand? = when {
    !pm25.isFinite() || pm25 < 0 -> null
    pm25 <= 15.5 -> AirBand.Clean
    pm25 <= 55.4 -> AirBand.Fair
    else -> AirBand.Dirty
}

internal fun validOpenAir(pm25: Double, ageSeconds: Long) = pm25.isFinite() && pm25 >= 0 && ageSeconds in -300L..10_800L

// Regional estimate uses a fixed Bogor sample, not the driver's coordinates.
internal suspend fun loadAirReading(): AirReading = withContext(Dispatchers.IO) {
    val u = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=-6.59&longitude=106.79&domains=cams_global&current=pm2_5&timezone=Asia%2FJakarta"
    val connection = URL(u).openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        check(connection.responseCode == 200)
        val body = connection.inputStream.use { stream ->
            val bytes = ByteArray(4097)
            var size = 0
            while (size < bytes.size) {
                val count = stream.read(bytes, size, bytes.size - size)
                if (count == -1) break
                size += count
            }
            check(size <= 4096)
            String(bytes, 0, size, Charsets.UTF_8)
        }
        val current = JSONObject(body).getJSONObject("current")
        val pm25 = current.optDouble("pm2_5", Double.NaN)
        val modeled = LocalDateTime.parse(current.getString("time")).atZone(TRIP_ZONE).toInstant()
        check(validOpenAir(pm25, java.time.Duration.between(modeled, java.time.Instant.now()).seconds))
        AirReading(pm25)
    } finally { connection.disconnect() }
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
