package id.sahaya.app

import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.location.Location
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.RenderMode

@Suppress("DEPRECATION") // MapLibre's native markers handle taps and survive camera movement.
@Composable
internal fun BogorMap(
    resetRequest: Int,
    onLoaded: () -> Unit,
    onError: () -> Unit,
    places: List<PlaceDistance>,
    onPlaceClick: (PlaceDistance) -> Unit,
    modifier: Modifier = Modifier,
    location: Location? = null,
    locateRequest: Int = 0,
    preview: Boolean = false,
    simulatedPosition: Pair<Double, Double>? = null
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val loaded = rememberUpdatedState(onLoaded)
    val error = rememberUpdatedState(onError)
    val selectPlace = rememberUpdatedState(onPlaceClick)
    val mapView = remember(context) {
        MapLibre.getInstance(context)
        MapView(context).apply {
            contentDescription = if (preview) "Peta lokasi kamu" else "Peta interaktif Kota Bogor"
            onCreate(null)
            addOnDidFinishLoadingMapListener { loaded.value() }
            addOnDidFailLoadingMapListener {
                Log.w("SahayaMap", "OpenFreeMap gagal dimuat: $it")
                error.value()
            }
            getMapAsync { map ->
                val start = location?.let { LatLng(it.latitude, it.longitude) } ?: LatLng(BOGOR_LAT, BOGOR_LON)
                map.cameraPosition = CameraPosition.Builder().target(start).zoom(if (location == null) 15.0 else 17.0).build()
                if (preview) map.uiSettings.setAllGesturesEnabled(false)
                map.setStyle("https://tiles.openfreemap.org/styles/liberty")
            }
        }
    }
    DisposableEffect(mapView, lifecycle) {
        val observer = object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = mapView.onStart()
            override fun onResume(owner: LifecycleOwner) = mapView.onResume()
            override fun onPause(owner: LifecycleOwner) = mapView.onPause()
            override fun onStop(owner: LifecycleOwner) = mapView.onStop()
        }
        val callbacks = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            override fun onLowMemory() = mapView.onLowMemory()
        }
        lifecycle.addObserver(observer)
        context.registerComponentCallbacks(callbacks)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterComponentCallbacks(callbacks)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }
    LaunchedEffect(mapView, resetRequest) {
        if (resetRequest > 0) mapView.getMapAsync { map ->
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(BOGOR_LAT, BOGOR_LON), 15.0))
        }
    }
    LaunchedEffect(mapView, places, simulatedPosition) {
        mapView.getMapAsync { map ->
            map.clear()
            val markers = places.associateBy { result ->
                map.addMarker(MarkerOptions().position(LatLng(result.place.latitude, result.place.longitude))).id
            }
            simulatedPosition?.let { (lat, lon) ->
                val drawable = checkNotNull(androidx.core.content.ContextCompat.getDrawable(context, R.drawable.map_driver))
                val bitmap = android.graphics.Bitmap.createBitmap(drawable.intrinsicWidth, drawable.intrinsicHeight, android.graphics.Bitmap.Config.ARGB_8888)
                drawable.setBounds(0, 0, bitmap.width, bitmap.height)
                drawable.draw(android.graphics.Canvas(bitmap))
                val driver = org.maplibre.android.annotations.IconFactory.getInstance(context).fromBitmap(bitmap)
                map.addMarker(MarkerOptions().position(LatLng(lat, lon)).icon(driver).title("Driver · Simulasi"))
            }
            map.setOnMarkerClickListener { marker ->
                markers[marker.id]?.let { selectPlace.value(it) }
                true
            }
        }
    }
    val centeredRequest = remember(mapView) { intArrayOf(-1) }
    LaunchedEffect(mapView, location, locateRequest) {
        mapView.getMapAsync { map ->
            map.getStyle { style ->
                val component = map.locationComponent
                try {
                    if (location != null && context.hasMapLocationPermission()) {
                        if (!component.isLocationComponentActivated) component.activateLocationComponent(
                            LocationComponentActivationOptions.builder(context, style)
                                    .useDefaultLocationEngine(false)
                                    .locationComponentOptions(LocationComponentOptions.builder(context)
                                        .foregroundDrawable(R.drawable.map_driver)
                                        .foregroundDrawableStale(R.drawable.map_driver)
                                        .build())
                                    .build()
                        )
                        component.isLocationComponentEnabled = true
                        component.renderMode = RenderMode.NORMAL
                        component.forceLocationUpdate(location)
                        if (preview || centeredRequest[0] != locateRequest) {
                            map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.latitude, location.longitude), 17.0))
                            centeredRequest[0] = locateRequest
                        }
                    } else if (component.isLocationComponentActivated) component.isLocationComponentEnabled = false
                } catch (_: SecurityException) {
                    // Android can revoke permission between the check and the map update.
                }
            }
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}
