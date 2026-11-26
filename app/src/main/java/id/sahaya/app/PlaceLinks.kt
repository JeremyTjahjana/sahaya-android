package id.sahaya.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.location.Location
import android.net.Uri

internal fun openPlaceDirections(context: Context, place: BogorPlace, origin: Location?): Boolean {
    val point = "${place.latitude},${place.longitude}"
    if (launch(context, Uri.parse("google.navigation:q=$point"), "com.google.android.apps.maps")) return true
    val fallback = if (origin != null) {
        Uri.parse("https://www.openstreetmap.org/directions").buildUpon()
            .appendQueryParameter("engine", "fossgis_osrm_car")
            .appendQueryParameter("route", "${origin.latitude},${origin.longitude};$point").build()
    } else {
        Uri.parse("https://www.openstreetmap.org/").buildUpon()
            .appendQueryParameter("mlat", place.latitude.toString())
            .appendQueryParameter("mlon", place.longitude.toString())
            .fragment("map=18/${place.latitude}/${place.longitude}").build()
    }
    return launch(context, fallback)
}

internal fun openPlaceLink(context: Context, place: BogorPlace, origin: Location?): Boolean {
    val point = "${place.latitude},${place.longitude}"
    val query = listOfNotNull(place.name, place.address, "Kota Bogor").joinToString(", ")
    val directions = place.category == PlaceCategory.Toilet
    if (directions && launch(context, Uri.parse("google.navigation:q=$point"), "com.google.android.apps.maps")) return true
    if (!directions && launch(context, Uri.parse("geo:0,0?q=${Uri.encode(query)}"), "com.google.android.apps.maps")) return true
    // AOSP's browser cannot handle Google's intent:// hand-off when Maps is absent.
    val fallback = when {
        !directions -> Uri.parse("https://www.google.com/search").buildUpon()
            .appendQueryParameter("q", "$query ulasan Google Maps").build()
        origin != null -> Uri.parse("https://www.openstreetmap.org/directions").buildUpon()
            .appendQueryParameter("engine", "fossgis_osrm_car")
            .appendQueryParameter("route", "${origin.latitude},${origin.longitude};$point").build()
        else -> Uri.parse("https://www.openstreetmap.org/").buildUpon()
            .appendQueryParameter("mlat", place.latitude.toString())
            .appendQueryParameter("mlon", place.longitude.toString())
            .fragment("map=18/${place.latitude}/${place.longitude}").build()
    }
    return launch(context, fallback)
}

private fun launch(context: Context, url: Uri, app: String? = null): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, url).apply { if (app != null) setPackage(app) })
    true
} catch (_: ActivityNotFoundException) {
    false
}
