package id.sahaya.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
@SuppressLint("MissingPermission")
internal suspend fun readQaAnchor(context: Context): QaAnchor? {
    fun eligible() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (!eligible()) return null
    val now = Instant.now()
    val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
    fun canReadSaved() = eligible() && prefs.getBoolean(TRACKING_ENABLED, false)
    val saved = withContext(Dispatchers.IO) {
        if (!canReadSaved() || !context.getDatabasePath("sahaya-trips.db").exists()) null else try {
            val cutoff = now.atZone(FATIGUE_WIB).toLocalDate().minusDays(6)
            TripStore.lock.withLock {
                if (!canReadSaved()) return@withLock null
                val row = TripDatabase.open(context).trips().lastTrustedPoint(cutoff.toString()) ?: return@withLock null
                val at = Instant.ofEpochMilli(row.wall)
                if (at > now || at < cutoff.atStartOfDay(FATIGUE_WIB).toInstant()) return@withLock null
                TripStore.epoch.get() to QaAnchor(QaPoint(row.lat, row.lon), at, true)
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }
    val live = if (!eligible() || !context.hasGms() || !context.isLocationEnabled()) null else {
        val token = CancellationTokenSource()
        try {
            withTimeoutOrNull(8_500) {
                val request = CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                    .setMaxUpdateAgeMillis(60_000).setDurationMillis(8_000).build()
                LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, token.token)
                    .await()?.let { qaGpsFix(it, SystemClock.elapsedRealtimeNanos(), Instant.now()) }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        finally { token.cancel() }
    }
    // If the stored point might have been erased during the foreground request, do not reuse it.
    return if (eligible()) pickQaAnchor(live, saved?.takeIf { TripStore.epoch.get() == it.first && canReadSaved() }?.second) else null
}
