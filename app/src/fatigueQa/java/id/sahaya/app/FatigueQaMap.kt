package id.sahaya.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable internal fun FatigueQaMap(initialAnchor: QaAnchor?, initialPoint: QaPoint?,
    use: (QaAnchor?, QaPoint?) -> Unit, cancel: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var anchor by remember { mutableStateOf(initialAnchor) }
    var point by remember { mutableStateOf(initialPoint) }
    var gpsDerived by remember { mutableStateOf(initialAnchor?.point == initialPoint && initialPoint != null) }
    var recenter by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var timeout by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun clearGps() { job?.cancel(); loading = false; anchor = null; if (gpsDerived) point = null; gpsDerived = false }
    fun read() {
        job?.cancel()
        job = scope.launch {
            loading = true
            try {
                val found = readQaAnchor(context)
                if (context.hasPreciseLocation()) {
                    anchor = found
                    if (found != null) { point = found.point; gpsDerived = true; recenter++ }
                } else clearGps()
            } finally { loading = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.hasPreciseLocation()) read() else clearGps()
    }
    DisposableEffect(lifecycle) {
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) { if (!context.hasPreciseLocation()) clearGps() }
            override fun onPause(owner: LifecycleOwner) { job?.cancel(); loading = false }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); job?.cancel() }
    }
    LaunchedEffect(attempt) { timeout = false; loaded = false; delay(12_000); timeout = !loaded }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            TextButton(onClick = cancel) { Text("Batal") }
            Text("Titik peta", Modifier.padding(12.dp))
        }
        if (context.googleMapsReady()) key(attempt) {
            FatigueQaGoogleMap(Modifier.fillMaxWidth().weight(1f), anchor, point, recenter,
                { point = it; gpsDerived = false }, { loaded = true; timeout = false })
        } else Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!context.googleMapsReady() || timeout) {
                Text("Peta belum tersedia")
                TextButton(onClick = { attempt++ }) { Text("Coba lagi") }
            }
            Text(if (loading) "Mencari GPS…" else anchor?.let { "GPS terakhir · ${fatigueTime(it.at)}${if (it.saved) " · Riwayat" else ""}" } ?: "GPS terakhir belum tersedia")
            if (point != null) Text("Titik pilihan")
            TextButton(onClick = {
                if (context.hasPreciseLocation()) read()
                else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }, enabled = !loading) { Text("Pakai GPS terakhir") }
            TextButton(onClick = { point = anchor?.point; gpsDerived = true; recenter++ }, enabled = anchor != null) { Text("Kembali ke GPS terakhir") }
            Button(onClick = { if (!context.hasPreciseLocation()) clearGps(); use(anchor, point) }, modifier = Modifier.fillMaxWidth()) { Text("Gunakan titik") }
        }
    }
}
@Composable internal fun FatigueQaGoogleMap(modifier: Modifier, anchor: QaAnchor?, draft: QaPoint?, recenterToken: Int,
    onPoint: (QaPoint) -> Unit, onLoaded: () -> Unit) {
    fun QaPoint.latLng() = LatLng(lat, lon)
    val start = draft?.latLng() ?: anchor?.point?.latLng() ?: LatLng(BOGOR_LAT, BOGOR_LON)
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(start, 16f) }
    val latest = rememberUpdatedState(onPoint)
    val marker = if (draft == null) null else key(recenterToken) { remember { MarkerState(draft.latLng()) } }
    LaunchedEffect(recenterToken) { if (recenterToken > 0) camera.move(CameraUpdateFactory.newLatLngZoom(start, 16f)) }
    LaunchedEffect(marker) {
        if (marker != null) snapshotFlow { marker.position }.collect { p ->
            if (p != draft?.latLng()) latest.value(QaPoint(p.latitude, p.longitude))
        }
    }
    GoogleMap(modifier = modifier, cameraPositionState = camera,
        uiSettings = MapUiSettings(mapToolbarEnabled = false, myLocationButtonEnabled = false, tiltGesturesEnabled = false),
        onMapLoaded = onLoaded, onMapClick = {
            if (marker == null) latest.value(QaPoint(it.latitude, it.longitude)) else marker.position = it
        }) {
        anchor?.let { Marker(state = rememberUpdatedMarkerState(it.point.latLng()), title = "GPS terakhir") }
        marker?.let { Marker(state = it, draggable = true, title = "Titik pilihan") }
    }
}
