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

private fun extractBracketArray(raw: String, startBracket: Int): String? {
    if (startBracket < 0 || startBracket >= raw.length || raw[startBracket] != '[') return null
    var depth = 0
    for (i in startBracket until raw.length) {
        when (raw[i]) {
            '[' -> depth++
            ']' -> {
                depth--
                if (depth == 0) return raw.substring(startBracket, i + 1)
            }
        }
    }
    return null
}

internal fun parseOsrmRouteJson(raw: String): RoadRouteResult? {
    if (!raw.contains("\"code\"") || !raw.contains("\"Ok\"")) return null
    val geoIndex = raw.indexOf("\"geometry\"").let { if (it >= 0) it else 0 }
    val coordsKey = raw.indexOf("\"coordinates\"", geoIndex)
    if (coordsKey < 0) return null
    val openBracket = raw.indexOf('[', coordsKey)
    val block = extractBracketArray(raw, openBracket) ?: return null
    val points = osrmPairRegex.findAll(block).mapNotNull { match ->
        val lon = match.groupValues[1].toDoubleOrNull() ?: return@mapNotNull null
        val lat = match.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
        if (lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
    }.toList()
    if (points.size < 2) return null
    val totalDistance = polylineDistanceMeters(points)
    return RoadRouteResult(points, totalDistance, roadFollowed = true)
}

internal fun decodePolyline6(encoded: String): List<Pair<Double, Double>> {
    val points = mutableListOf<Pair<Double, Double>>()
    var index = 0
    var lat = 0
    var lon = 0
    val len = encoded.length
    while (index < len) {
        var shift = 0
        var result = 0
        while (index < len) {
            val b = encoded[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
            if (b < 0x20) break
        }
        lat += if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
        shift = 0
        result = 0
        while (index < len) {
            val b = encoded[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
            if (b < 0x20) break
        }
        lon += if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
        val latDeg = lat / 1_000_000.0
        val lonDeg = lon / 1_000_000.0
        if (latDeg.isFinite() && lonDeg.isFinite() && latDeg in -90.0..90.0 && lonDeg in -180.0..180.0) {
            points += latDeg to lonDeg
        }
    }
    return points
}

internal fun parseValhallaRouteJson(raw: String): RoadRouteResult? {
    val combined = mutableListOf<Pair<Double, Double>>()
    var cursor = 0
    while (cursor < raw.length) {
        val keyIdx = raw.indexOf("\"shape\"", cursor)
        if (keyIdx < 0) break
        val colonIdx = raw.indexOf(':', keyIdx + 7)
        if (colonIdx < 0) break
        var quoteStart = colonIdx + 1
        while (quoteStart < raw.length && raw[quoteStart].isWhitespace()) quoteStart++
        if (quoteStart >= raw.length || raw[quoteStart] != '"') {
            cursor = colonIdx + 1
            continue
        }
        val sb = StringBuilder()
        var i = quoteStart + 1
        var closed = false
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                val next = raw[i + 1]
                when (next) {
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    '/' -> sb.append('/')
                    'u' -> if (i + 5 < raw.length) {
                        raw.substring(i + 2, i + 6).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                        i += 4
                    }
                    else -> sb.append(next)
                }
                i += 2
            } else if (c == '"') {
                closed = true
                i++
                break
            } else {
                sb.append(c)
                i++
            }
        }
        cursor = i
        if (!closed || sb.isEmpty()) continue
        val leg = decodePolyline6(sb.toString())
        if (leg.size >= 2) {
            if (combined.isNotEmpty() && combined.last() == leg.first()) {
                combined.addAll(leg.drop(1))
            } else {
                combined.addAll(leg)
            }
        }
    }
    if (combined.size < 2) return null
    return RoadRouteResult(combined, polylineDistanceMeters(combined), roadFollowed = true)
}

private fun fetchOsrmUrl(baseUrl: String, waypoints: List<DevWaypoint>): RoadRouteResult? {
    val coordsPath = waypoints.joinToString(";") {
        String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat)
    }
    val url = URL("$baseUrl/$coordsPath?overview=full&geometries=geojson&continue_straight=false")
    val conn = url.openConnection() as HttpsURLConnection
    return try {
        conn.requestMethod = "GET"
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("User-Agent", "SAHAYA-Android/0.5.9")
        if (conn.responseCode != 200) return null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        parseOsrmRouteJson(body)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

private fun fetchValhallaMotorcycle(waypoints: List<DevWaypoint>): RoadRouteResult? {
    val locationsJson = waypoints.joinToString(",") { wp ->
        String.format(Locale.US, "{\"lat\":%.6f,\"lon\":%.6f}", wp.lat, wp.lon)
    }
    val payload = "{\"locations\":[$locationsJson],\"costing\":\"motorcycle\"}"
    val url = URL("https://valhalla1.openstreetmap.de/route")
    val conn = url.openConnection() as HttpsURLConnection
    return try {
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("User-Agent", "SAHAYA-Android/0.5.9")
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode != 200) return null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        parseValhallaRouteJson(body)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

private fun fetchRoadRouteAcrossProviders(waypoints: List<DevWaypoint>): RoadRouteResult? =
    fetchOsrmUrl("https://routing.openstreetmap.de/routed-car/route/v1/driving", waypoints)
        ?: fetchOsrmUrl("https://router.project-osrm.org/route/v1/driving", waypoints)
        ?: fetchValhallaMotorcycle(waypoints)

internal suspend fun resolveRoadRoute(waypoints: List<DevWaypoint>): RoadRouteResult {
    // Never return straight-line building-cutting fallback coordinates as a road route.
    val unresolved = RoadRouteResult(emptyList(), 0.0, roadFollowed = false)
    if (waypoints.size < 2) return unresolved
    val key = roadRouteCacheKey(waypoints)
    synchronized(roadRouteCache) { roadRouteCache[key]?.let { return it } }
    return withContext(Dispatchers.IO) {
        val direct = fetchRoadRouteAcrossProviders(waypoints)
        if (direct != null) {
            synchronized(roadRouteCache) { roadRouteCache[key] = direct }
            return@withContext direct
        }
        if (waypoints.size > 2) {
            val stitched = mutableListOf<Pair<Double, Double>>()
            var allResolved = true
            for ((a, b) in waypoints.zipWithNext()) {
                val leg = fetchRoadRouteAcrossProviders(listOf(a, b))
                if (leg == null || leg.points.size < 2) {
                    allResolved = false
                    break
                }
                if (stitched.isNotEmpty() && stitched.last() == leg.points.first()) {
                    stitched.addAll(leg.points.drop(1))
                } else {
                    stitched.addAll(leg.points)
                }
            }
            if (allResolved && stitched.size >= 2) {
                val combined = RoadRouteResult(stitched, polylineDistanceMeters(stitched), roadFollowed = true)
                synchronized(roadRouteCache) { roadRouteCache[key] = combined }
                return@withContext combined
            }
        }
        unresolved
    }
}
