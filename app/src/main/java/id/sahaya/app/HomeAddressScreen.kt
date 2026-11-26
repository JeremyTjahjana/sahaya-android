package id.sahaya.app

import android.content.Context
import android.location.Geocoder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.RectangularBounds
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.maps.android.compose.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

internal data class HomeAddressSuggestion(
    val id: String,
    val label: String,
    val lat: Double? = null,
    val lon: Double? = null,
)

internal interface HomeAddressLookup {
    suspend fun search(query: String): List<HomeAddressSuggestion>
    suspend fun locate(suggestion: HomeAddressSuggestion): LatLng?
}

internal class AndroidHomeAddressLookup(private val context: Context) : HomeAddressLookup {
    private val bogorBounds = RectangularBounds.newInstance(
        LatLng(-6.70, 106.70),
        LatLng(-6.48, 106.89),
    )

    override suspend fun search(query: String): List<HomeAddressSuggestion> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val placesResults = searchWithPlaces(trimmed)
        if (placesResults.isNotEmpty()) return placesResults
        val geoResults = searchWithGeocoder(trimmed)
        if (geoResults.isNotEmpty()) return geoResults
        return searchWithNominatim(trimmed)
    }

    override suspend fun locate(suggestion: HomeAddressSuggestion): LatLng? {
        if (suggestion.lat != null && suggestion.lon != null) {
            return LatLng(suggestion.lat, suggestion.lon)
        }
        val client = if (BuildConfig.PLACES_ENABLED && context.googleMapsReady()) newPlacesClient(context) else null
        if (client != null && !suggestion.id.startsWith("geo:")) {
            val located = withTimeoutOrNull(8_000L) {
                suspendCancellableCoroutine { cont ->
                    val request = FetchPlaceRequest.newInstance(suggestion.id, listOf(Place.Field.LOCATION))
                    client.fetchPlace(request)
                        .addOnSuccessListener { resp ->
                            if (cont.isActive) cont.resume(resp.place.location)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
            }
            if (located != null) return located
        }
        return searchWithGeocoder(suggestion.label).firstOrNull()?.let { s ->
            if (s.lat != null && s.lon != null) LatLng(s.lat, s.lon) else null
        }
    }

    private suspend fun searchWithPlaces(query: String): List<HomeAddressSuggestion> {
        if (!BuildConfig.PLACES_ENABLED || !context.googleMapsReady()) return emptyList()
        val client = newPlacesClient(context) ?: return emptyList()
        val token = AutocompleteSessionToken.newInstance()
        val request = FindAutocompletePredictionsRequest.builder()
            .setLocationBias(bogorBounds)
            .setCountries(listOf("ID"))
            .setSessionToken(token)
            .setQuery(query)
            .build()
        return withTimeoutOrNull(6_000L) {
            suspendCancellableCoroutine { cont ->
                client.findAutocompletePredictions(request)
                    .addOnSuccessListener { resp ->
                        val items = resp.autocompletePredictions.take(5).map { pred ->
                            HomeAddressSuggestion(
                                id = pred.placeId,
                                label = pred.getFullText(null).toString(),
                            )
                        }
                        if (cont.isActive) cont.resume(items)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(emptyList())
                    }
            }
        } ?: emptyList()
    }

    @Suppress("DEPRECATION")
    private suspend fun searchWithGeocoder(query: String): List<HomeAddressSuggestion> = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext emptyList()
        try {
            val geocoder = Geocoder(context, Locale.forLanguageTag("id-ID"))
            val biasedQuery = if (query.contains("bogor", true) || query.contains("indonesia", true)) query else "$query, Bogor"
            val list = geocoder.getFromLocationName(biasedQuery, 5, -6.75, 106.65, -6.45, 106.95)
                ?.takeIf { it.isNotEmpty() }
                ?: geocoder.getFromLocationName(query, 5)
            list.orEmpty().mapIndexedNotNull { idx, addr ->
                val lat = addr.latitude
                val lon = addr.longitude
                if (!lat.isFinite() || !lon.isFinite()) return@mapIndexedNotNull null
                val line = addr.getAddressLine(0)
                    ?: listOfNotNull(addr.featureName, addr.thoroughfare, addr.subLocality, addr.locality)
                        .distinct().joinToString(", ").ifBlank { query }
                HomeAddressSuggestion("geo:$idx:$lat:$lon", line, lat, lon)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun searchWithNominatim(query: String): List<HomeAddressSuggestion> = withContext(Dispatchers.IO) {
        try {
            val q = if (query.contains("bogor", true) || query.contains("indonesia", true)) query else "$query, Bogor, Indonesia"
            val encoded = android.net.Uri.encode(q)
            val url = java.net.URL("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=5&countrycodes=id&q=$encoded")
            val conn = url.openConnection() as javax.net.ssl.HttpsURLConnection
            try {
                conn.requestMethod = "GET"
                conn.connectTimeout = 5_000
                conn.readTimeout = 5_000
                conn.setRequestProperty("User-Agent", "SAHAYA-Android/0.5.6")
                if (conn.responseCode != 200) return@withContext emptyList()
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val latRe = Regex("\"lat\"\\s*:\\s*\"(-?[0-9.]+)\"")
                val lonRe = Regex("\"lon\"\\s*:\\s*\"(-?[0-9.]+)\"")
                val nameRe = Regex("\"display_name\"\\s*:\\s*\"([^\"]+)\"")
                val lats = latRe.findAll(raw).map { it.groupValues[1].toDoubleOrNull() }.toList()
                val lons = lonRe.findAll(raw).map { it.groupValues[1].toDoubleOrNull() }.toList()
                val names = nameRe.findAll(raw).map { it.groupValues[1].replace("\\\"", "\"") }.toList()
                val count = minOf(lats.size, lons.size, names.size)
                (0 until count).mapNotNull { i ->
                    val la = lats[i] ?: return@mapNotNull null
                    val lo = lons[i] ?: return@mapNotNull null
                    HomeAddressSuggestion("nom:$i:$la:$lo", names[i], la, lo)
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
}

@Composable internal fun GoogleHomeAddressScreen(
    back: () -> Unit,
    finish: (HomeLocation?) -> Unit,
    editing: Boolean = false,
    stepNumber: Int = 5,
    totalSteps: Int = 6,
) {
    val context = LocalContext.current
    val devicePosition = rememberMapLocation(1)
    val lookup = remember(context) { AndroidHomeAddressLookup(context) }
    HomeAddressScreen(
        back = back,
        finish = { home -> if (editing && home == null) back() else finish(home) },
        lookup = lookup,
        gps = devicePosition.location?.takeIf {
            @Suppress("DEPRECATION")
            val trusted = !it.isFromMockProvider && it.accuracy in 0f..40f
            trusted && (android.os.SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000 in 0L..30_000L
        }?.let { LatLng(it.latitude, it.longitude) },
        initial = remember { HomeLocationStore.read(context) },
        stepNumber = stepNumber,
        totalSteps = totalSteps,
    ) { modifier, target, pin, choose ->
        if (context.googleMapsReady()) {
            val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(target ?: LatLng(BOGOR_LAT, BOGOR_LON), 17f) }
            LaunchedEffect(target) { target?.let { camera.animate(CameraUpdateFactory.newLatLngZoom(it, 17f)) } }
            GoogleMap(
                modifier,
                cameraPositionState = camera,
                onMapClick = choose,
                uiSettings = MapUiSettings(mapToolbarEnabled = false),
            ) {
                pin?.let {
                    Marker(
                        state = rememberUpdatedMarkerState(it),
                        title = "Pin rumah pilihanmu",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN),
                    )
                    Circle(
                        center = it,
                        radius = 100.0,
                        strokeColor = OnboardingGreen,
                        fillColor = Color(0x22176241),
                        strokeWidth = 2f,
                    )
                }
            }
        } else Box(modifier) { Txt("Google Maps belum tersedia. Kamu bisa melewati langkah ini.") }
    }
}

@Composable internal fun HomeAddressScreen(
    back: () -> Unit,
    finish: (HomeLocation?) -> Unit,
    lookup: HomeAddressLookup?,
    gps: LatLng?,
    initial: HomeLocation? = null,
    stepNumber: Int = 5,
    totalSteps: Int = 6,
    map: @Composable (Modifier, LatLng?, LatLng?, (LatLng) -> Unit) -> Unit,
) {
    var lat by rememberSaveable { mutableStateOf(initial?.latitude) }
    var lon by rememberSaveable { mutableStateOf(initial?.longitude) }
    var confirmed by rememberSaveable { mutableStateOf(initial?.hasPin == true) }
    var enabled by rememberSaveable { mutableStateOf(initial?.gated == true) }
    var label by rememberSaveable { mutableStateOf(initial?.label.orEmpty()) }
    var target by remember { mutableStateOf<LatLng?>(initial?.takeIf { it.hasPin }?.let { LatLng(it.latitude!!, it.longitude!!) }) }
    var suggestions by remember { mutableStateOf(emptyList<HomeAddressSuggestion>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var suppressDebounce by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pin = lat?.let { a -> lon?.let { b -> LatLng(a, b) } }

    fun applyPin(pos: LatLng, autoConfirm: Boolean = true, newLabel: String? = null) {
        lat = pos.latitude
        lon = pos.longitude
        target = pos
        confirmed = autoConfirm
        if (autoConfirm) enabled = true
        if (newLabel != null) {
            suppressDebounce = true
            label = newLabel
        }
        suggestions = emptyList()
        message = ""
    }

    fun selectSuggestion(suggestion: HomeAddressSuggestion) {
        busy = true
        scope.launch {
            try {
                val pos = lookup?.locate(suggestion)
                if (pos != null) {
                    applyPin(pos, autoConfirm = true, newLabel = suggestion.label)
                } else {
                    message = "Koordinat alamat belum ditemukan. Ketuk peta untuk menaruh pin."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Alamat belum bisa dibuka. Ketuk peta untuk menaruh pin."
            } finally {
                busy = false
            }
        }
    }

    fun runSearch(autoSelectFirst: Boolean = false) {
        if (lookup == null || label.trim().length < 2) return
        busy = true
        scope.launch {
            try {
                val found = lookup.search(label.trim())
                suggestions = found
                message = if (found.isEmpty()) "Alamat tidak ditemukan. Coba kata kunci lain atau ketuk peta." else ""
                if (autoSelectFirst && found.isNotEmpty()) {
                    selectSuggestion(found.first())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Pencarian gagal. Ketuk peta untuk memilih pin rumah."
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(label, lookup) {
        if (lookup == null) return@LaunchedEffect
        if (suppressDebounce) {
            suppressDebounce = false
            return@LaunchedEffect
        }
        val q = label.trim()
        if (q.length < 3) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(420)
        try {
            busy = true
            suggestions = lookup.search(q)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            suggestions = emptyList()
        } finally {
            busy = false
        }
    }

    val chooseOnMap: (LatLng) -> Unit = { pos ->
        lat = pos.latitude
        lon = pos.longitude
        confirmed = true
        enabled = true
        message = ""
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OnboardingProgress(stepNumber, back, totalSteps = totalSteps)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Alamat Rumah", 26, true)
                Box(Modifier.size(40.dp).background(OnboardingMint, CircleShape), contentAlignment = Alignment.Center) {
                    Art(R.drawable.v3_helmet, Modifier.size(26.dp))
                }
            }
            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(200) },
                modifier = Modifier.fillMaxWidth().testTag("home-address-query"),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { NavGlyph(3, Color(0xFF4F6255)) },
                label = { Txt("Cari atau ketik alamat rumah") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(autoSelectFirst = true) }),
                trailingIcon = {
                    if (lookup != null) {
                        TextButton(
                            enabled = label.trim().length >= 2 && !busy,
                            modifier = Modifier.semantics { contentDescription = "Cari alamat rumah" },
                            onClick = { runSearch(autoSelectFirst = true) },
                        ) { Txt(if (busy) "..." else "Cari", 13, true, OnboardingGreen) }
                    }
                },
            )
            if (suggestions.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFD7E4D9)),
                    shadowElevation = 3.dp,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        suggestions.forEachIndexed { idx, suggestion ->
                            if (idx > 0) HorizontalDivider(color = Color(0xFFE9EEEB))
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { selectSuggestion(suggestion) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                NavGlyph(3, OnboardingGreen)
                                Txt(suggestion.label, 13, modifier = Modifier.weight(1f), max = 2)
                            }
                        }
                    }
                }
            }
            Txt("Ketik alamat lalu pilih saran, atau ketuk peta langsung untuk menaruh pin rumah.", 11, color = Color(0xFF4F6255))
        }
        Gap(8)
        map(Modifier.fillMaxWidth().height(270.dp), target ?: pin, pin, chooseOnMap)
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = Color.White,
            shadowElevation = 4.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(42.dp).height(4.dp).align(Alignment.CenterHorizontally)
                    .background(Color(0xFFD0D8D3), CircleShape))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (gps != null) OutlinedButton(
                        onClick = { applyPin(gps, autoConfirm = true) },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Txt("Pakai posisi ini", 12, true, OnboardingGreen)
                    }
                    if (pin != null && confirmed) {
                        Surface(color = OnboardingMint, shape = CircleShape) {
                            Txt("Pin rumah terpasang (radius 100 m)", 11, true, OnboardingGreen, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(
                        checked = enabled && confirmed,
                        onCheckedChange = { enabled = it },
                        enabled = confirmed,
                        modifier = Modifier.testTag("home-exit-toggle").semantics { contentDescription = "Deteksi Keluar Rumah" },
                    )
                    Column(Modifier.weight(1f)) {
                        Txt("Deteksi Keluar Rumah", 16, true)
                        Txt("Otomatis siap mencatat saat kamu keluar dari radius 100 m rumah.", 12, color = Color(0xFF4F6255))
                    }
                }
                if (message.isNotBlank()) Txt(message, 13, color = Color(0xFF9A2D22))
                OnboardingActions(
                    label = if (stepNumber < totalSteps) "Simpan & Lanjut" else "Simpan & Selesai",
                    next = {
                        finish(HomeLocation(lat.takeIf { confirmed }, lon.takeIf { confirmed }, label, enabled && confirmed))
                    },
                    skip = { finish(null) },
                )
            }
        }
    }
}
