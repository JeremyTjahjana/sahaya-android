package id.sahaya.app

internal const val TRIP_REST_MS = 10_800_000L
internal const val MAX_CAPTURE_ACCURACY_METERS = 50f
internal const val MAX_POINT_ACCURACY_METERS = 45f
internal const val MAX_FIX_AGE_MS = 60_000L
internal const val MAX_CONTINUOUS_GAP_MS = 90_000L
internal const val MAX_FATIGUE_CHUNK_MS = 45_000L
internal const val MIN_SAVE_DISTANCE_METERS = 30.0
internal const val MIN_SAVE_INTERVAL_MS = 4_000L

internal data class TripFix(val wall: Long, val elapsed: Long, val lat: Double, val lon: Double,
    val accuracy: Float, val dayKey: String, val speedMps: Float? = null)
internal data class CaptureState(val activeMs: Long = 0, val movingMs: Long = 0,
    val segment: Long = 0, val last: TripFix? = null, val written: TripFix? = null,
    val notified: Boolean = false, val breakBeforeNext: Boolean = true)
internal data class AcceptedFatigueSpan(val startWall: Long, val endWall: Long, val moving: Boolean, val inPilot: Boolean = false)
// Covers Kota Bogor and immediate pilot surroundings (~15 km from Bogor center).
internal fun fatigueInForecastArea(lat: Double, lon: Double, accuracy: Float): Boolean {
    val dy = (lat - (-6.5991108683)) * 111_200
    val dx = (lon - 106.7970459765) * 110_460
    return kotlin.math.hypot(dx, dy) + accuracy <= 15_000
}
internal data class CaptureStep(val next: CaptureState, val point: TripFix?, val notice: Boolean,
    val accepted: AcceptedFatigueSpan? = null)
internal fun TripFix.isStructurallyValid(): Boolean = elapsed >= 0 &&
    lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0 &&
    accuracy.isFinite() && accuracy >= 0f

internal fun TripFix.isCaptureFix(nowElapsed: Long): Boolean = isStructurallyValid() &&
    accuracy <= MAX_CAPTURE_ACCURACY_METERS && nowElapsed - elapsed in 0L..MAX_FIX_AGE_MS

internal fun continuousTripPair(dt: Long, meters: Double): Boolean =
    dt in 1L..MAX_CONTINUOUS_GAP_MS && meters.isFinite() && meters in 0.0..(45.0 * dt / 1000.0)

internal fun captureStep(state: CaptureState, fix: TripFix?, nowElapsed: Long,
    withinShift: Boolean, distance: (TripFix, TripFix) -> Double): CaptureStep {
    if (!withinShift || fix == null || !fix.isStructurallyValid()) {
        return CaptureStep(state.copy(breakBeforeNext = true), null, false)
    }
    if (!fix.isCaptureFix(nowElapsed)) {
        // Ignore a transient noisy/stale real GPS fix without severing the active route segment.
        return CaptureStep(state, null, false)
    }
    val last = state.last
    if (last != null && fix.elapsed <= last.elapsed) return CaptureStep(state, null, false)
    val dt = if (last != null) fix.elapsed - last.elapsed else 0
    val meters = if (last != null) distance(last, fix) else 0.0
    // Ignore impossible single-frame GPS teleport spikes without corrupting the active segment.
    if (last != null && !state.breakBeforeNext && dt in 1L..20_000L &&
        (!meters.isFinite() || meters > maxOf(250.0, 45.0 * dt / 1000.0))) {
        return CaptureStep(state, null, false)
    }
    val continuous = !state.breakBeforeNext && continuousTripPair(dt, meters)
    val splitDay = last != null && last.dayKey != fix.dayKey
    val newSegment = !continuous || splitDay
    val dopplerMoving = fix.speedMps != null && fix.speedMps.isFinite() && fix.speedMps >= 2.2f &&
        meters >= maxOf(10.0, minOf(last?.accuracy ?: fix.accuracy, fix.accuracy) * 0.5)
    val distanceThreshold = if (last != null) maxOf(last.accuracy, fix.accuracy, dt * 0.0028f, 15f).toDouble() else Double.MAX_VALUE
    val moving = continuous && last != null && (dopplerMoving || meters >= distanceThreshold)
    val total = state.activeMs + if (continuous) dt else 0
    val trigger = !state.notified && total >= TRIP_REST_MS
    val written = state.written
    val minSaveMeters = maxOf(MIN_SAVE_DISTANCE_METERS, fix.accuracy * 1.25)
    val save = newSegment || written == null ||
        (moving && fix.accuracy <= MAX_POINT_ACCURACY_METERS &&
            fix.elapsed - written.elapsed >= MIN_SAVE_INTERVAL_MS &&
            distance(written, fix) >= minSaveMeters)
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
    if (deltaMs !in 1L..MAX_CONTINUOUS_GAP_MS) return emptyMap()
    val end = java.time.Instant.ofEpochMilli(endWall)
    val date = end.atZone(TRIP_ZONE).toLocalDate()
    val midnight = date.atStartOfDay(TRIP_ZONE).toInstant().toEpochMilli()
    val today = (endWall - midnight).coerceIn(0L, deltaMs)
    return buildMap {
        if (today < deltaMs) put(date.minusDays(1).toString(), deltaMs - today)
        if (today > 0) put(date.toString(), today)
    }
}
