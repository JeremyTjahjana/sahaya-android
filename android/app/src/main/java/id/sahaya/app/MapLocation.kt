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

internal fun Context.hasMapLocationPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal data class MapLocationState(
    val location: Location? = null,
    val message: String = "Ketuk Lokasi saya untuk menampilkan posisi perangkat.",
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
                state = MapLocationState(location, "Posisi perangkat ditemukan · akurasi ±${location.accuracy.toInt()} m")
            }
            override fun onProviderDisabled(provider: String) {
                state = MapLocationState(message = "Layanan lokasi berubah. Aktifkan lokasi lalu ketuk Lokasi saya.", gpsDisabled = true)
            }
            override fun onProviderEnabled(provider: String) = Unit
            @Deprecated("Legacy Android location callback")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        fun stop() { manager.removeUpdates(listener) }
        fun start() {
            if (request == 0) { state = MapLocationState(); return }
            stop()
            state = MapLocationState(message = "Mencari posisi perangkat…")
            if (!context.hasMapLocationPermission()) {
                state = MapLocationState()
                return
            }
            val precise = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val providers = listOfNotNull(
                LocationManager.GPS_PROVIDER.takeIf { precise && manager.isProviderEnabled(it) },
                LocationManager.NETWORK_PROVIDER.takeIf { manager.isProviderEnabled(it) }
            )
            if (providers.isEmpty()) {
                state = MapLocationState(message = "Aktifkan layanan lokasi perangkat. Jika memakai lokasi perkiraan, layanan jaringan juga diperlukan.", gpsDisabled = true)
                return
            }
            try {
                providers.forEach { manager.requestLocationUpdates(it, 3_000L, 5f, listener, Looper.getMainLooper()) }
            } catch (_: SecurityException) {
                stop()
                state = MapLocationState(message = "Izin lokasi berubah. Ketuk Lokasi saya untuk mengizinkan kembali.")
            }
        }
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) = start()
            override fun onPause(owner: LifecycleOwner) {
                stop()
                state = MapLocationState()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); stop() }
    }
    LaunchedEffect(request, state.message) {
        if (request > 0 && state.message == "Mencari posisi perangkat…") {
            delay(20_000)
            if (state.location == null) state = MapLocationState(message = "Posisi belum ditemukan. Pastikan GPS aktif dan coba lagi.")
        }
    }
    return state
}
