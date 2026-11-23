package id.sahaya.app

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun rememberRestCommunity(): RestCommunity? {
    val context = LocalContext.current.applicationContext
    return remember(context) { RestCommunity.open(context) }
}

private suspend fun <T> tryPilot(block: suspend () -> T): Result<T> = try {
    val result = withTimeoutOrNull(20_000) { Result.success(block()) }
    result ?: Result.failure(IllegalStateException("Request timed out"))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

internal suspend fun submitRest(context: Context, community: RestCommunity, id: String, payload: RestPayload): String? {
    if (community.auth.currentUser == null && tryPilot { community.signIn(context) }.isFailure) {
        return "Login Google belum berhasil. Draf tersimpan di HP."
    }
    return if (tryPilot { community.submit(id, payload) }.isSuccess) null
    else "Usulan belum terkonfirmasi. Draf tersimpan; coba kirim lagi."
}

@Composable
internal fun RestReviewDialog(community: RestCommunity, changed: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uid by remember { mutableStateOf(community.auth.currentUser?.uid) }
    DisposableEffect(community) {
        val listener = FirebaseAuth.AuthStateListener { uid = it.currentUser?.uid }
        community.auth.addAuthStateListener(listener)
        onDispose { community.auth.removeAuthStateListener(listener) }
    }
    var items by remember(uid) { mutableStateOf(emptyList<RestProposal>()) }
    var active by remember(uid) { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var loading by remember(uid) { mutableStateOf(uid != null) }
    var reload by remember { mutableIntStateOf(0) }
    var selected by remember(uid) { mutableStateOf<RestProposal?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(uid, reload) {
        val account = uid ?: return@LaunchedEffect
        loading = true
        active = false
        val access = tryPilot { community.isReviewer(account) }
        active = access.getOrNull() == true
        if (active) {
            val result = tryPilot { community.pending() }
            items = result.getOrDefault(emptyList())
            if (result.isFailure) message = "Daftar usulan belum bisa dimuat."
        } else {
            items = emptyList()
            if (access.isFailure) message = "Akses pilot belum bisa diperiksa."
        }
        loading = false
    }
    val item = selected
    if (item != null && active) {
        AlertDialog(onDismissRequest = { if (!working) selected = null }, title = { Text(item.payload.name) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                RestPayloadText(item.payload)
                val p = item.payload.point
                TextButton(onClick = { openPlaceLink(context, item.payload.place(item.id), null) }) { Text("Lihat titik di peta") }
                Text("${item.voters.size}/$REST_APPROVALS konfirmasi. Konfirmasi hanya jika titik ini benar, umum, dan layak untuk rehat.")
                if (!p.valid) Text("Titik tidak valid.")
                message?.let { Text(it) }
            } },
            confirmButton = { TextButton(enabled = !working && uid?.let(item::canConfirm) == true, onClick = {
                message = null
                working = true
                scope.launch {
                    val result = tryPilot { community.confirm(item.id) }
                    working = false
                    if (result.isSuccess) {
                        selected = null
                        reload++
                        if (result.getOrNull() == true) {
                            changed()
                            message = "Konfirmasi tersimpan. Tempat sudah tampil di Maps."
                        } else message = "Konfirmasi diproses. Daftar diperbarui."
                    } else message = "Konfirmasi belum berhasil. Coba lagi."
                }
            }) { Text(if (working) "Memproses…" else "Konfirmasi") } },
            dismissButton = { TextButton(enabled = !working, onClick = { selected = null; message = null }) { Text("Kembali") } })
        return
    }
    AlertDialog(onDismissRequest = { if (!working) onClose() }, title = { Text("Verifikasi pilot") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                uid == null -> Text("Masuk dengan Google. Hanya driver pilot yang telah didaftarkan yang bisa mengonfirmasi tempat.")
                loading -> Text("Memeriksa akses…")
                !active -> Text("Akun ini belum terdaftar sebagai pemeriksa pilot.")
                items.isEmpty() -> Text("Belum ada usulan yang menunggu verifikasi.")
                else -> items.forEach { proposal ->
                    val status = when {
                        proposal.author == uid -> "Usulanmu"
                        uid in proposal.voters -> "Sudah dikonfirmasi"
                        else -> "${proposal.voters.size}/$REST_APPROVALS"
                    }
                    TextButton(onClick = { selected = proposal; message = null }) { Text("${proposal.payload.name} · $status") }
                }
            }
            message?.let { Text(it) }
            if (uid != null && !loading) {
                Row {
                    TextButton(enabled = !working, onClick = { message = null; reload++ }) { Text("Muat ulang") }
                    TextButton(enabled = !working, onClick = {
                        working = true
                        scope.launch {
                            tryPilot { community.signOut(context) }
                            selected = null
                            message = null
                            working = false
                        }
                    }) { Text("Keluar akun") }
                }
            }
        } },
        confirmButton = {
            if (uid == null) TextButton(enabled = !working, onClick = {
                working = true
                scope.launch {
                    message = if (tryPilot { community.signIn(context) }.isSuccess) null else "Login Google belum berhasil."
                    working = false
                }
            }) { Text(if (working) "Memproses…" else "Masuk dengan Google") }
            else TextButton(enabled = !working, onClick = onClose) { Text("Tutup") }
        }, dismissButton = { if (uid == null) TextButton(enabled = !working, onClick = onClose) { Text("Batal") } })
}

@Composable
internal fun RestPublishedDialog(place: PublicRestPlace, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(onDismissRequest = onClose, title = { Text(place.payload.name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Terverifikasi oleh $REST_APPROVALS driver pilot")
            RestPayloadText(place.payload)
            TextButton(onClick = { openPlaceLink(context, place.payload.place(place.id), null) }) { Text("Petunjuk jalan") }
        }
    }, confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } })
}

@Composable
internal fun RestDraftsDialog(records: List<PlaceExtra>, close: () -> Unit, open: (BogorPlace) -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("Draf dan usulan") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            records.asReversed().forEach { entry ->
                TextButton(onClick = { open(entry.place) }) {
                    Text("${entry.place.name} · ${if (entry.submitted) "Sudah diajukan" else "Draf lokal"}")
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Tutup") } })
}

internal fun nearPublished(places: Collection<PublicRestPlace>, origin: android.location.Location?, category: PlaceCategory?): List<PlaceDistance> {
    val items = places.map { it.payload.place(it.id) }
    return (category?.let { listOf(it) } ?: PlaceCategory.entries).flatMap {
        nearbyPlaces(items, it, origin?.latitude ?: BOGOR_LAT, origin?.longitude ?: BOGOR_LON).places
    }.sortedBy { it.meters }
}

@Composable
private fun RestPayloadText(payload: RestPayload) {
    Text(payload.category.label)
    if (payload.facilities.isNotEmpty()) Text(payload.facilities.joinToString(" · ") { it.label })
    payload.price?.let { Text(if (it.min == it.max) "Rp${it.min}" else "Rp${it.min}–Rp${it.max}") }
    if (payload.note.isNotBlank()) Text(payload.note)
}

@Composable
internal fun RestPinPicker(initial: RestPoint?, onChosen: (RestPoint) -> Unit, onClose: () -> Unit) {
    var point by remember { mutableStateOf(initial) }
    val start = initial ?: RestPoint(BOGOR_LAT, BOGOR_LON)
    val context = LocalContext.current
    val google = remember(context) { context.googleMapsReady() }
    AlertDialog(onDismissRequest = onClose, title = { Text("Pilih titik tempat umum") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (google) "Geser peta lalu ketuk lokasi tempat." else "Masukkan koordinat tempat umum.")
            if (google) {
                RestGooglePin(start, point) { point = it }
            } else {
                var lat by remember { mutableStateOf(initial?.lat?.toString().orEmpty()) }
                var lon by remember { mutableStateOf(initial?.lon?.toString().orEmpty()) }
                fun update(a: String, b: String) {
                    point = a.replace(',', '.').toDoubleOrNull()?.let { x ->
                        b.replace(',', '.').toDoubleOrNull()?.let { y -> RestPoint(x, y).takeIf { it.valid } }
                    }
                }
                OutlinedTextField(lat, { lat = it.take(24); update(lat, lon) }, label = { Text("Lintang") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lon, { lon = it.take(24); update(lat, lon) }, label = { Text("Bujur") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        }
    }, confirmButton = { TextButton(enabled = point?.valid == true, onClick = { point?.let(onChosen) }) { Text("Pakai titik") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Batal") } })
}

@Composable
private fun RestGooglePin(start: RestPoint, point: RestPoint?, onTap: (RestPoint) -> Unit) {
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(start.lat, start.lon), 16f)
    }
    GoogleMap(modifier = Modifier.fillMaxWidth().height(220.dp), cameraPositionState = camera,
        uiSettings = MapUiSettings(mapToolbarEnabled = false, tiltGesturesEnabled = false),
        onMapClick = { onTap(RestPoint(it.latitude, it.longitude)) }) {
        point?.let { Marker(state = rememberUpdatedMarkerState(LatLng(it.lat, it.lon)), title = "Titik tempat") }
    }
}
