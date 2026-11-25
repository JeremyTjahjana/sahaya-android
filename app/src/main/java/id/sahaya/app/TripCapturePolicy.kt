package id.sahaya.app

internal const val TRIP_REST_MS = 10_800_000L
internal data class TripFix(val wall: Long, val elapsed: Long, val lat: Double, val lon: Double,
    val accuracy: Float, val dayKey: String)
internal data class CaptureState(val activeMs: Long = 0, val movingMs: Long = 0,
    val segment: Long = 0, val last: TripFix? = null, val written: TripFix? = null,
    val notified: Boolean = false, val breakBeforeNext: Boolean = true)
internal data class AcceptedFatigueSpan(val startWall: Long, val endWall: Long, val moving: Boolean, val inPilot: Boolean = false)
// A local forecast reference, not a kelurahan boundary or a measurement at the rider.
internal fun fatigueInForecastArea(lat: Double, lon: Double, accuracy: Float): Boolean {
    val dy = (lat - (-6.5991108683)) * 111_200
    val dx = (lon - 106.7970459765) * 110_460
    return kotlin.math.hypot(dx, dy) + accuracy <= 2_000
}
internal data class CaptureStep(val next: CaptureState, val point: TripFix?, val notice: Boolean,
    val accepted: AcceptedFatigueSpan? = null)
internal fun TripFix.isCaptureFix(nowElapsed: Long): Boolean = elapsed >= 0 &&
    lat in -90.0..90.0 && lon in -180.0..180.0 && accuracy in 0f..40f && nowElapsed - elapsed in 0L..30_000L

internal fun continuousTripPair(dt: Long, meters: Double): Boolean =
    dt in 1L..45_000L && meters in 0.0..(45.0 * dt / 1000.0)

internal fun captureStep(state: CaptureState, fix: TripFix?, nowElapsed: Long,
    withinShift: Boolean, distance: (TripFix, TripFix) -> Double): CaptureStep {
    if (!withinShift || fix == null || !fix.isCaptureFix(nowElapsed)) {
        return CaptureStep(state.copy(breakBeforeNext = true), null, false)
    }
    val last = state.last
    if (last != null && fix.elapsed <= last.elapsed) return CaptureStep(state, null, false)
    val dt = if (last != null) fix.elapsed - last.elapsed else 0
    val meters = if (last != null) distance(last, fix) else 0.0
    val continuous = !state.breakBeforeNext && continuousTripPair(dt, meters)
    val splitDay = last != null && last.dayKey != fix.dayKey
    val newSegment = !continuous || splitDay
    val moving = continuous && last != null && meters >= maxOf(last.accuracy, fix.accuracy, dt * 0.0028f).toDouble()
    val total = state.activeMs + if (continuous) dt else 0
    val trigger = !state.notified && total >= TRIP_REST_MS
    val written = state.written
    val save = newSegment || written == null ||
        (fix.elapsed - written.elapsed >= 5_000L && distance(written, fix) >= 100.0)
    return CaptureStep(state.copy(activeMs = total,
        movingMs = state.movingMs + if (moving) dt else 0,
        segment = state.segment + if (newSegment) 1 else 0,
        last = fix, written = if (save) fix else written,
        notified = state.notified || trigger, breakBeforeNext = false), if (save) fix else null, trigger,
        if (continuous) AcceptedFatigueSpan(fix.wall - dt, fix.wall, moving,
            moving && fatigueInForecastArea(last.lat, last.lon, last.accuracy) &&
                fatigueInForecastArea(fix.lat, fix.lon, fix.accuracy)) else null)
}

// Work time follows accepted elapsed intervals, partitioned by the driver's WIB date.
internal fun splitTripWork(endWall: Long, deltaMs: Long): Map<String, Long> {
    if (deltaMs !in 1L..45_000L) return emptyMap()
    val end = java.time.Instant.ofEpochMilli(endWall)
    val date = end.atZone(TRIP_ZONE).toLocalDate()
    val midnight = date.atStartOfDay(TRIP_ZONE).toInstant().toEpochMilli()
    val today = (endWall - midnight).coerceIn(0L, deltaMs)
    return buildMap {
        if (today < deltaMs) put(date.minusDays(1).toString(), deltaMs - today)
        if (today > 0) put(date.toString(), today)
    }
}
