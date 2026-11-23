package id.sahaya.app

import android.content.Context
import android.content.pm.PackageManager
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.tasks.Task
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.CircularBounds
import com.google.android.libraries.places.api.model.PhotoMetadata
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.PlacesClient
import com.google.android.libraries.places.api.net.SearchNearbyRequest
import com.google.android.libraries.places.api.net.SearchNearbyResponse
import java.util.Locale
import kotlin.math.round

internal enum class GooglePlaceCategory(val types: List<String>) {
    Food(listOf("restaurant", "food_court")), Coffee(listOf("cafe", "coffee_shop")),
    Shop(listOf("convenience_store", "grocery_store")), Toilet(listOf("public_bathroom")),
}
internal fun newPlacesClient(context: Context): PlacesClient? {
    return try {
    val app = context.applicationContext
    if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(app) != ConnectionResult.SUCCESS) return null
    @Suppress("DEPRECATION")
    val info = app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
    val apiKey = info.metaData?.getString("com.google.android.geo.API_KEY")?.takeIf { it.isNotBlank() } ?: return null
    if (!Places.isInitialized()) Places.initializeWithNewPlacesApiEnabled(app, apiKey, Locale.forLanguageTag("id-ID"))
    Places.createClient(app)
    } catch (_: RuntimeException) { null }
}

@Suppress("DEPRECATION") // Reuse Nearby photo metadata for the existing thumbnail slot.
internal fun googleSearchRequest(point: LatLng, category: GooglePlaceCategory?, radiusM: Int): SearchNearbyRequest {
    require(radiusM == 2_000 || radiusM == 5_000)
    val center = LatLng(round(point.latitude * 1000) / 1000, round(point.longitude * 1000) / 1000)
    return SearchNearbyRequest.builder(CircularBounds.newInstance(center, radiusM.toDouble()), listOf(
        Place.Field.ID, Place.Field.DISPLAY_NAME, Place.Field.LOCATION, Place.Field.PRICE_RANGE,
        Place.Field.PRICE_LEVEL, Place.Field.RATING, Place.Field.USER_RATING_COUNT, Place.Field.PHOTO_METADATAS,
    ) + if (category == null) listOf(Place.Field.TYPES) else emptyList())
        .setIncludedTypes(category?.types ?: GooglePlaceCategory.entries.flatMap { it.types }).setMaxResultCount(12)
        .setRankPreference(SearchNearbyRequest.RankPreference.DISTANCE).build()
}
internal fun requestGoogleNearby(client: PlacesClient, request: SearchNearbyRequest): Task<SearchNearbyResponse> =
    client.searchNearby(request)

internal fun Context.googleMapsReady(): Boolean {
    if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) != ConnectionResult.SUCCESS) return false
    @Suppress("DEPRECATION")
    val info = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
    return !info.metaData?.getString("com.google.android.geo.API_KEY").isNullOrBlank()
}

@Suppress("DEPRECATION")
internal data class GoogleVenue(val id: String, val range: RupiahRange?, val level: Int?,
    val rating: Double?, val ratings: Int?, val attributions: List<String>, val photo: PhotoMetadata? = null)

@Suppress("DEPRECATION")
internal fun mapGooglePlace(place: Place, category: PlaceCategory?, origin: LatLng): PlaceDistance? {
    val id = place.id?.takeIf { it.isNotBlank() } ?: return null
    val point = place.location ?: return null
    if (!point.latitude.isFinite() || !point.longitude.isFinite()) return null
    val name = place.displayName?.takeIf { it.isNotBlank() } ?: return null
    val low = place.priceRange?.startPrice?.let { MoneyInput(it.currencyCode, it.units, it.nanos) }
    val high = place.priceRange?.endPrice?.let { MoneyInput(it.currencyCode, it.units, it.nanos) }
    val distance = FloatArray(1)
    android.location.Location.distanceBetween(origin.latitude, origin.longitude, point.latitude, point.longitude, distance)
    val matched = category ?: place.placeTypes.orEmpty().firstNotNullOfOrNull { type ->
        PlaceCategory.entries.firstOrNull { type in it.googleCategory().types }
    } ?: return null
    return PlaceDistance(BogorPlace("google:$id", name, matched, point.latitude, point.longitude, null), distance[0].toDouble(),
        GoogleVenue(id, rupiahRange(low, high), place.priceLevel?.takeIf { it in 0..4 },
            place.rating?.takeIf { it.isFinite() && it in 0.0..5.0 }, place.userRatingCount?.takeIf { it >= 0 }, place.attributions.orEmpty(),
            place.photoMetadatas?.firstOrNull()))
}

internal fun PlaceCategory.googleCategory(): GooglePlaceCategory = when (this) {
    PlaceCategory.Food -> GooglePlaceCategory.Food
    PlaceCategory.Coffee -> GooglePlaceCategory.Coffee
    PlaceCategory.Shop -> GooglePlaceCategory.Shop
    PlaceCategory.Toilet -> GooglePlaceCategory.Toilet
}
