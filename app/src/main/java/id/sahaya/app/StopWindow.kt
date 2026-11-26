package id.sahaya.app

import kotlin.math.cos
import kotlin.math.hypot

internal const val STOP_MILLIS = 10 * 60_000L

/** Requires a recent drive and continuous accurate fixes at one spot. Never classifies a stop as rest. */
internal class StopWindow {
    private var anchor: Pair<Double, Double>? = null
    private var last: Long? = null
    private var since = 0L
    private var armed = false
    private var sent = false

    fun reset() {
        anchor = null
        last = null
        armed = false
        sent = false
    }

    fun sample(now: Long, lat: Double, lon: Double, accuracy: Float, traveling: Boolean): Long? {
        val delta = last?.let { now - it }
        last = now
        if (accuracy !in 0f..MAX_CAPTURE_ACCURACY_METERS || !lat.isFinite() || !lon.isFinite()) {
            anchor = null
            return null
        }
        if (traveling) {
            armed = true
            sent = false
            anchor = lat to lon
            since = now
            return null
        }
        if (!armed || sent) return null
        val center = anchor
        val distance = center?.let { (a, b) -> 111_200 * hypot(lat - a, (lon - b) * cos(Math.toRadians(a))) }
        if (delta == null || delta !in 1..MAX_CONTINUOUS_GAP_MS || distance == null || distance > maxOf(30f, accuracy)) {
            anchor = lat to lon
            since = now
            return null
        }
        val duration = now - since
        if (duration < STOP_MILLIS) return null
        sent = true
        return duration
    }
}
