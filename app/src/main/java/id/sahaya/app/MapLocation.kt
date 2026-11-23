package id.sahaya.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

internal fun Context.hasMapLocationPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal data class MapLocationState(
    val location: Location? = null,
    val message: String = "",
    val gpsDisabled: Boolean = false
)

@SuppressLint("MissingPermission") // Checked again on every resume; revocation is also handled below.
@Composable
internal fun rememberMapLocation(request: Int): MapLocationState {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var state by remember { mutableStateOf(MapLocationState()) }
    DisposableEffect(request, lifecycle) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (!location.hasAccuracy() || !location.accuracy.isFinite() || location.accuracy<0 ||
                    !location.latitude.isFinite() || !location.longitude.isFinite() ||
                    (android.os.SystemClock.elapsedRealtimeNanos()-location.elapsedRealtimeNanos)/1_000_000 !in 0L..60_000L) return
                state = MapLocationState(location)
            }
            override fun onProviderDisabled(provider: String) {
                state = MapLocationState(gpsDisabled = true)
            }
            override fun onProviderEnabled(provider: String) = Unit
            @Deprecated("Legacy Android location callback")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        val fused = if (context.hasGms()) LocationServices.getFusedLocationProviderClient(context) else null
        var resumed = false
        var generation = 0
        var fusedCallback: LocationCallback? = null
        fun stop() {
            generation++
            fusedCallback?.let { fused?.removeLocationUpdates(it) }
            fusedCallback = null
            runCatching { manager.removeUpdates(listener) }
        }
        fun startPlatform(precise: Boolean) {
            val providers = listOfNotNull(
                LocationManager.GPS_PROVIDER.takeIf { precise && manager.isProviderEnabled(it) },
                LocationManager.NETWORK_PROVIDER.takeIf { manager.isProviderEnabled(it) }
            )
            if (providers.isEmpty()) {
                state = MapLocationState(gpsDisabled = true)
                return
            }
            try { providers.forEach { manager.requestLocationUpdates(it, 3_000L, 5f, listener, Looper.getMainLooper()) } }
            catch (_: SecurityException) { stop(); state = MapLocationState() }
        }
        fun start() {
            if (request == 0) { state = MapLocationState(); return }
            stop()
            state = MapLocationState()
            if (!context.hasMapLocationPermission()) {
                state = MapLocationState()
                return
            }
            val precise = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (fused == null) { startPlatform(precise); return }
            val current = generation
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    if (resumed && generation == current) result.lastLocation?.let(listener::onLocationChanged)
                }
            }
            fusedCallback = callback
            try {
                val priority = if (precise) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
                val request = LocationRequest.Builder(priority, 3_000L).setMinUpdateDistanceMeters(5f).setMaxUpdateAgeMillis(60_000L).build()
                fused.requestLocationUpdates(request, callback, Looper.getMainLooper()).addOnFailureListener {
                    if (resumed && generation == current && context.hasMapLocationPermission()) startPlatform(precise)
                }
            } catch (_: SecurityException) { state = MapLocationState() }
        }
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) { resumed = true; start() }
            override fun onPause(owner: LifecycleOwner) {
                resumed = false
                stop()
                state = MapLocationState()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { resumed = false; lifecycle.removeObserver(observer); stop() }
    }
    return state
}
