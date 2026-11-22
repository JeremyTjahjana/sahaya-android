package id.sahaya.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.*

internal const val BOGOR_LAT = -6.5971
internal const val BOGOR_LON = 106.8060

internal enum class PlaceCategory(val label: String) { Food("Tempat makan"), Shop("Toko"), Toilet("Toilet") }
internal data class BogorPlace(val id: String, val name: String, val category: PlaceCategory,
    val latitude: Double, val longitude: Double, val address: String?)
internal data class PlaceDistance(val place: BogorPlace, val meters: Double)
internal data class NearbyPlaces(val radiusKm: Int, val places: List<PlaceDistance>)

internal suspend fun loadBogorPlaces(context: Context): List<BogorPlace> = withContext(Dispatchers.IO) {
    val data = context.assets.open("bogor-places.json").bufferedReader().use { JSONArray(it.readText()) }
    List(data.length()) { index ->
        val place = data.getJSONObject(index)
        BogorPlace(place.getString("id"), place.getString("name"),
            PlaceCategory.valueOf(place.getString("category")), place.getDouble("lat"),
            place.getDouble("lon"), place.optString("address").takeIf { it.isNotBlank() })
    }
}

internal fun nearbyPlaces(places: List<BogorPlace>, category: PlaceCategory, latitude: Double, longitude: Double,
    order: Comparator<PlaceDistance>? = null): NearbyPlaces {
    val origin = Math.toRadians(latitude)
    val sorted = places.asSequence().filter { it.category == category }.map { place ->
        val lat = Math.toRadians(place.latitude)
        val dLon = Math.toRadians(place.longitude - longitude)
        val a = sin((lat - origin) / 2).pow(2) + cos(origin) * cos(lat) * sin(dLon / 2).pow(2)
        PlaceDistance(place, 12_742_000 * asin(sqrt(a.coerceIn(0.0, 1.0))))
    }.filter { it.meters <= 5_000 }.sortedWith(compareBy<PlaceDistance> { it.meters }.thenBy { it.place.id }).toList()
    val close = sorted.takeWhile { it.meters <= 2_000 }
    val candidates = close.ifEmpty { sorted }
    val ordered = if (order == null) candidates else candidates.sortedWith(order)
    return NearbyPlaces(if (close.isEmpty()) 5 else 2, ordered.take(10))
}
