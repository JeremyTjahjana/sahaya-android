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

internal data class AirReading(val pm25: Double)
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
