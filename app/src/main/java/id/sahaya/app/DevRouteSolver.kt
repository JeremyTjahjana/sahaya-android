package id.sahaya.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal data class RoadRouteResult(
    val points: List<Pair<Double, Double>>,
    val distanceMeters: Double,
    val roadFollowed: Boolean,
)

private val roadRouteCache = mutableMapOf<String, RoadRouteResult>()
private val osrmCoordsBlockRegex = Regex("\"coordinates\"\\s*:\\s*\\[(\\[.*?\\])\\]", RegexOption.DOT_MATCHES_ALL)
private val osrmPairRegex = Regex("\\[\\s*(-?[0-9]+(?:\\.[0-9]+)?)\\s*,\\s*(-?[0-9]+(?:\\.[0-9]+)?)\\s*\\]")

internal fun roadRouteCacheKey(waypoints: List<DevWaypoint>): String =
    waypoints.joinToString("|") { String.format(Locale.US, "%.5f,%.5f", it.lat, it.lon) }

internal fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
        kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
        kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
    return 2 * r * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
}

internal fun polylineDistanceMeters(points: List<Pair<Double, Double>>): Double =
    if (points.size < 2) 0.0 else points.zipWithNext().sumOf { (a, b) ->
        haversineMeters(a.first, a.second, b.first, b.second)
    }

internal fun parseOsrmRouteJson(raw: String): RoadRouteResult? {
    if (!raw.contains("\"code\"") || !raw.contains("\"Ok\"")) return null
    val block = osrmCoordsBlockRegex.find(raw)?.groupValues?.getOrNull(1) ?: return null
    val points = osrmPairRegex.findAll(block).mapNotNull { match ->
        val lon = match.groupValues[1].toDoubleOrNull() ?: return@mapNotNull null
        val lat = match.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
        if (lat.isFinite() && lon.isFinite()) lat to lon else null
    }.toList()
    if (points.size < 2) return null
    val totalDistance = polylineDistanceMeters(points)
    return RoadRouteResult(points, totalDistance, roadFollowed = true)
}

internal suspend fun resolveRoadRoute(waypoints: List<DevWaypoint>): RoadRouteResult {
    val fallbackPoints = waypoints.map { it.lat to it.lon }
    val fallback = RoadRouteResult(fallbackPoints, devTrackDistanceMeters(waypoints), roadFollowed = false)
    if (waypoints.size < 2) return fallback
    val key = roadRouteCacheKey(waypoints)
    synchronized(roadRouteCache) { roadRouteCache[key]?.let { return it } }
    return withContext(Dispatchers.IO) {
        try {
            val coordsPath = waypoints.joinToString(";") {
                String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat)
            }
            val url = URL("https://router.project-osrm.org/route/v1/driving/$coordsPath?overview=full&geometries=geojson")
            val conn = url.openConnection() as HttpsURLConnection
            try {
                conn.requestMethod = "GET"
                conn.connectTimeout = 6_000
                conn.readTimeout = 6_000
                conn.setRequestProperty("User-Agent", "SAHAYA-Android/0.5.5")
                if (conn.responseCode != 200) return@withContext fallback
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseOsrmRouteJson(body)?.also { parsed ->
                    synchronized(roadRouteCache) { roadRouteCache[key] = parsed }
                } ?: fallback
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            fallback
        }
    }
}
