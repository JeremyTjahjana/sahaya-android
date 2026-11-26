package id.sahaya.app

import android.location.Location
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.maps.android.compose.*

@Composable
internal fun SahayaGoogleMap(
    resetRequest: Int, onLoaded: () -> Unit, onError: () -> Unit,
    places: List<PlaceDistance>, onPlaceClick: (PlaceDistance) -> Unit,
    modifier: Modifier = Modifier, location: Location? = null, locateRequest: Int = 0,
    preview: Boolean = false,
    lines: List<List<Pair<Double, Double>>> = emptyList(),
    routeMarker: Pair<Double, Double>? = null,
    waypoints: List<DevWaypoint> = emptyList(),
) {
    val context = LocalContext.current
    val ready = remember(context) { context.googleMapsReady() }
    if (!ready) {
        OpenBogorMap(resetRequest, onLoaded, onError, places.filter { it.google == null }, onPlaceClick, modifier, location, locateRequest, preview, lines, routeMarker)
        return
    }
    val hasRoute = routeMarker != null || lines.any { it.isNotEmpty() }
    val driver = location?.let { LatLng(it.latitude, it.longitude) }
    val start = driver?.takeUnless { hasRoute } ?: LatLng(BOGOR_LAT,BOGOR_LON)
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(start,15f) }
    var loaded by remember { mutableStateOf(false) }
    var driverCentered by remember { mutableStateOf(false) }
    val loadCallback by rememberUpdatedState(onLoaded)
    val errorCallback by rememberUpdatedState(onError)
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(12_000); if (!loaded) errorCallback() }
    LaunchedEffect(resetRequest, loaded) {
        if (loaded && resetRequest > 0) camera.move(CameraUpdateFactory.newLatLngZoom(LatLng(BOGOR_LAT,BOGOR_LON),15f))
    }
    LaunchedEffect(loaded, driver, hasRoute) {
        if (!loaded || driver == null) return@LaunchedEffect
        val gesturing = camera.isMoving && camera.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE
        val zoom = driverCameraZoom(driverCentered, camera.position.zoom, hasRoute, gesturing) ?: return@LaunchedEffect
        camera.move(CameraUpdateFactory.newCameraPosition(CameraPosition.builder(camera.position).target(driver).zoom(zoom).build()))
        driverCentered = true
    }
    val driverIcon=remember(loaded) {
        if (!loaded) null else {
            val drawable=checkNotNull(androidx.core.content.ContextCompat.getDrawable(context,R.drawable.map_driver))
            val bitmap=android.graphics.Bitmap.createBitmap(drawable.intrinsicWidth,drawable.intrinsicHeight,android.graphics.Bitmap.Config.ARGB_8888)
            drawable.setBounds(0,0,bitmap.width,bitmap.height); drawable.draw(android.graphics.Canvas(bitmap))
            BitmapDescriptorFactory.fromBitmap(bitmap)
        }
    }
    LaunchedEffect(lines, loaded) {
        if (loaded && lines.any { it.isNotEmpty() }) {
            val points = lines.flatten().map { LatLng(it.first,it.second) }
            if (points.size == 1) camera.move(CameraUpdateFactory.newLatLngZoom(points.first(),16f))
            else camera.move(CameraUpdateFactory.newLatLngBounds(LatLngBounds.builder().apply { points.forEach { include(it) } }.build(),64))
        }
    }
    GoogleMap(modifier=modifier, cameraPositionState=camera,
        contentPadding = PaddingValues(bottom = if (preview) 54.dp else if (lines.isNotEmpty() || routeMarker != null) 160.dp else 0.dp),
        uiSettings=MapUiSettings(zoomControlsEnabled=!preview, scrollGesturesEnabled=!preview,
            zoomGesturesEnabled=!preview, tiltGesturesEnabled=!preview, rotationGesturesEnabled=!preview, mapToolbarEnabled=false),
        onMapLoaded={ loaded=true; loadCallback() }) {
        places.forEach { result ->
            key(result.place.id) {
                Marker(state=rememberUpdatedMarkerState(LatLng(result.place.latitude,result.place.longitude)),
                    title=result.place.name, snippet=if (result.google == null) "Komunitas SAHAYA" else "Google Places",
                    icon=BitmapDescriptorFactory.defaultMarker(if (result.google == null) BitmapDescriptorFactory.HUE_GREEN else BitmapDescriptorFactory.HUE_ORANGE),
                    onClick={ onPlaceClick(result); true })
            }
        }
        location?.let {
            Marker(state=rememberUpdatedMarkerState(LatLng(it.latitude,it.longitude)),title="Posisi kamu",icon=driverIcon)
            Circle(center=LatLng(it.latitude,it.longitude),radius=it.accuracy.toDouble().coerceAtLeast(0.0),
                fillColor=Color(0x2211663B),strokeColor=Color(0xFF11663B),strokeWidth=1f)
        }
        routeMarker?.let { Marker(state=rememberUpdatedMarkerState(LatLng(it.first,it.second)),title="Titik GPS terakhir tersimpan",icon=driverIcon) }
        waypoints.forEachIndexed { idx, wp ->
            val letter = ('A' + idx).toString()
            key("wp-$idx-${wp.lat}-${wp.lon}") {
                Marker(
                    state = rememberUpdatedMarkerState(LatLng(wp.lat, wp.lon)),
                    title = "Titik $letter · ${wp.name}",
                    snippet = "Rute Sintetis Mode Dev",
                    icon = BitmapDescriptorFactory.defaultMarker(
                        if (idx == 0) BitmapDescriptorFactory.HUE_AZURE
                        else if (idx == waypoints.lastIndex) BitmapDescriptorFactory.HUE_RED
                        else BitmapDescriptorFactory.HUE_GREEN
                    ),
                )
            }
        }
        lines.filter { it.size >= 2 }.forEach { line -> Polyline(points=line.map { LatLng(it.first,it.second) },color=Color(0xFF1BA75F),width=11f) }
    }
}
