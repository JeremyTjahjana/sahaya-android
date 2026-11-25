package id.sahaya.app

import android.location.Location
import android.os.Build
import java.time.Instant

internal data class QaPoint(val lat: Double, val lon: Double) {
    init { require(lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) }
}
internal data class QaAnchor(val point: QaPoint, val at: Instant, val saved: Boolean)
internal fun pickQaAnchor(device: QaAnchor?, saved: QaAnchor?): QaAnchor? =
    listOfNotNull(device, saved).maxWithOrNull(compareBy<QaAnchor> { it.at }.thenBy { !it.saved })
internal fun qaGpsFix(location: Location, elapsedNanos: Long, now: Instant): QaAnchor? {
    @Suppress("DEPRECATION")
    val mock = if (Build.VERSION.SDK_INT >= 31) location.isMock else location.isFromMockProvider
    val age = (elapsedNanos - location.elapsedRealtimeNanos) / 1_000_000
    if (mock || location.elapsedRealtimeNanos <= 0 || elapsedNanos < location.elapsedRealtimeNanos ||
        age !in 0L..60_000L || !location.hasAccuracy() || location.accuracy !in 0f..40f) return null
    val time = Instant.ofEpochMilli(location.time)
    if (time > now || time < now.minusSeconds(120)) return null
    return runCatching { QaAnchor(QaPoint(location.latitude, location.longitude), time, false) }.getOrNull()
}
