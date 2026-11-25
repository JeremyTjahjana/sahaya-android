package id.sahaya.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.maps.android.compose.*
import kotlinx.coroutines.launch

internal data class HomeAddressSuggestion(val id: String, val label: String)
internal interface HomeAddressLookup {
    suspend fun search(query: String): List<HomeAddressSuggestion>
    suspend fun locate(suggestion: HomeAddressSuggestion): LatLng?
}

@Composable internal fun GoogleHomeAddressScreen(back: () -> Unit, finish: (HomeLocation?) -> Unit, editing: Boolean = false) {
    val context = LocalContext.current
    val devicePosition = rememberMapLocation(1)
    // Address lookup is deliberately absent until Places address-search quotas and policies are verified.
    HomeAddressScreen(back, { home -> if (editing && home == null) back() else finish(home) }, null, devicePosition.location?.takeIf {
        @Suppress("DEPRECATION")
        val trusted = !it.isFromMockProvider && it.accuracy in 0f..40f
        trusted && (android.os.SystemClock.elapsedRealtimeNanos()-it.elapsedRealtimeNanos)/1_000_000 in 0L..30_000L
    }?.let { LatLng(it.latitude, it.longitude) },
        initial = remember { HomeLocationStore.read(context) }) { modifier, target, pin, choose ->
        if (context.googleMapsReady()) {
            val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(target ?: LatLng(BOGOR_LAT, BOGOR_LON), 17f) }
            LaunchedEffect(target) { target?.let { camera.move(CameraUpdateFactory.newLatLngZoom(it, 17f)) } }
            GoogleMap(modifier, cameraPositionState = camera, onMapClick = choose,
                uiSettings = MapUiSettings(mapToolbarEnabled = false)) {
                pin?.let {
                    Marker(state = rememberUpdatedMarkerState(it), title = "Pin rumah pilihanmu",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
                    Circle(center = it, radius = 100.0, strokeColor = OnboardingGreen, fillColor = Color(0x22176241), strokeWidth = 2f)
                }
            }
        } else Box(modifier) { Txt("Google Maps belum tersedia. Kamu bisa melewati langkah ini.") }
    }
}

@Composable internal fun HomeAddressScreen(
    back: () -> Unit, finish: (HomeLocation?) -> Unit, lookup: HomeAddressLookup?, gps: LatLng?,
    initial: HomeLocation? = null,
    map: @Composable (Modifier, LatLng?, LatLng?, (LatLng) -> Unit) -> Unit,
) {
    var lat by rememberSaveable { mutableStateOf(initial?.latitude) }
    var lon by rememberSaveable { mutableStateOf(initial?.longitude) }
    var confirmed by rememberSaveable { mutableStateOf(initial?.hasPin == true) }
    var enabled by rememberSaveable { mutableStateOf(initial?.gated == true) }
    var label by rememberSaveable { mutableStateOf(initial?.label.orEmpty()) }
    var query by rememberSaveable { mutableStateOf("") }
    var target by remember { mutableStateOf<LatLng?>(null) }
    var suggestions by remember { mutableStateOf(emptyList<HomeAddressSuggestion>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pin = lat?.let { a -> lon?.let { b -> LatLng(a, b) } }
    val choose: (LatLng) -> Unit = { lat = it.latitude; lon = it.longitude; confirmed = false; enabled = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OnboardingProgress(5, back)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Txt("Alamat Rumah", 26, true)
                Box(Modifier.size(40.dp).background(OnboardingMint, CircleShape),
                    contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Art(R.drawable.v3_helmet, Modifier.size(26.dp))
                }
            }
            if (lookup != null) {
                OutlinedTextField(query, { query = it.take(200) }, Modifier.fillMaxWidth().testTag("home-address-query"),
                    singleLine = true, shape = RoundedCornerShape(14.dp),
                    label = { Txt("Cari alamat rumah") }, trailingIcon = {
                        TextButton(enabled = query.isNotBlank() && !busy, modifier = Modifier.semantics { contentDescription = "Cari dengan Google" }, onClick = {
                            busy = true
                            scope.launch { try { suggestions = lookup.search(query.trim()); message = if (suggestions.isEmpty()) "Alamat tidak ditemukan." else "" }
                                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                                catch (_: Exception) { message = "Pencarian gagal. Pilih pin di peta." }
                                finally { busy = false } }
                        }) { Txt("Cari") }
                    })
                Txt("Pencarian diproses Google. Hasil hanya mengarahkan peta; pilih pin sendiri.", 11)
                suggestions.forEach { suggestion -> TextButton(onClick = { scope.launch {
                    try { target = lookup.locate(suggestion); suggestions = emptyList() }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { message = "Alamat belum bisa dibuka. Pilih pin di peta." }
                } }) { Txt(suggestion.label) } }
            }
        }
        Gap(8)
        map(Modifier.fillMaxWidth().height(270.dp), target ?: pin, pin, choose)
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = Color.White,
            shadowElevation = 4.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(42.dp).height(4.dp).align(androidx.compose.ui.Alignment.CenterHorizontally)
                    .background(Color(0xFFD0D8D3), CircleShape))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    if (gps != null) OutlinedButton(onClick = { target = gps; choose(gps) }, shape = RoundedCornerShape(12.dp)) {
                        Txt("Pakai posisi ini", 12, true, OnboardingGreen)
                    }
                    if (pin != null && !confirmed) Button(onClick = { confirmed = true },
                        colors = ButtonDefaults.buttonColors(containerColor = OnboardingGreen, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp)) {
                        Txt("Konfirmasi pin rumah", 12, true, Color.White)
                    }
                }
                OutlinedTextField(label, { label = it.take(200) }, Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = { NavGlyph(3, Color(0xFF4F6255)) },
                    label = { Txt("Alamat rumah (opsional)") })
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(enabled && confirmed, { enabled = it }, enabled = confirmed,
                        modifier = Modifier.testTag("home-exit-toggle").semantics { contentDescription = "Deteksi Keluar Rumah" })
                    Column(Modifier.weight(1f)) {
                        Txt("Deteksi Keluar Rumah", 16, true)
                        Txt("Otomatis siap mencatat saat kamu keluar dari radius 100 m rumah.", 12, color = Color(0xFF4F6255))
                    }
                }
                if (message.isNotBlank()) Txt(message, 13)
                OnboardingActions("Simpan & Selesai", {
                    finish(HomeLocation(lat.takeIf { confirmed }, lon.takeIf { confirmed }, label, enabled && confirmed))
                }, { finish(null) })
            }
        }
    }
}
