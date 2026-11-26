package id.sahaya.app

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.libraries.places.api.model.PhotoMetadata
import android.widget.TextView
import android.text.method.LinkMovementMethod
import android.text.Html

internal fun visiblePlaces(state: NearbyUiState, places: List<BogorPlace>, extras: PlaceExtrasStore,
    latitude: Double, longitude: Double, simulated: Boolean): List<PlaceDistance> {
    if (simulated || state.community) {
        val local=if (simulated) extras.contributedPlaces(true).filter { it.id.startsWith("demo:") } else places+extras.contributedPlaces()
        val nearby = if (state.category == null && !state.restOnly) PlaceCategory.entries.flatMap {
            nearbyPlaces(local, it, latitude, longitude).places
        }.distinctBy { it.place.id }.sortedBy { it.meters } else nearbyPlaces(local,state.category ?: PlaceCategory.Food,latitude,longitude).places
        return if (state.cheapest) sortByPrice(nearby,extras) else nearby
    }
    val localAdded = extras.contributedPlaces().filter { state.category == null || it.category == state.category }.map { place ->
        val dist = FloatArray(1)
        android.location.Location.distanceBetween(latitude, longitude, place.latitude, place.longitude, dist)
        PlaceDistance(place, dist[0].toDouble(), null)
    }
    val combined = (state.results + localAdded).distinctBy { it.place.id }
    val byId = combined.associateBy { it.place.id }
    val ranked = combined.map { item ->
        val extraPrice = extras.recordFor(item.place)?.price?.let { RupiahRange(it.min, it.max.takeIf { m -> m > it.min }) }
        RankedPlace(item.place.id, item.meters, item.google?.range ?: extraPrice, item.google?.level)
    }
    return (if (state.restOnly) restSuggestions(ranked) else rankedPlaces(ranked, state.cheapest)).mapNotNull { byId[it.id] }
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("DEPRECATION")
@Composable internal fun HomePlaces(state: NearbyUiState, results: List<PlaceDistance>, extras: PlaceExtrasStore,
    simulated: Boolean, consent: Boolean, setConsent: (Boolean)->Unit, onPlaceClick: (PlaceDistance)->Unit, max: Int = 3, compact: Boolean = false, photoRefresh: Int = 0) {
    val uri=LocalUriHandler.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val local = simulated || state.community
    var categoryMenu by remember { mutableStateOf(false) }
    var orderMenu by remember { mutableStateOf(false) }
    Txt(if (simulated) "Tempat · Simulasi" else "Tempat Terdekat", 18, true)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box {
            FilterChip(false, { categoryMenu = true }, label = { Txt("Kategori: ${state.category?.label ?: "Semua"}", 11) })
            DropdownMenu(categoryMenu, { categoryMenu = false }) {
                DropdownMenuItem(text = { Txt("Semua") }, onClick = { state.choose(null); categoryMenu = false })
                PlaceCategory.entries.forEach { type -> DropdownMenuItem(text = { Txt(type.label) }, onClick = { state.choose(type); categoryMenu = false }) }
            }
        }
        Box {
            FilterChip(false, { orderMenu = true }, label = { Txt("Urutkan: ${if (state.cheapest) "Termurah" else "Terdekat"}", 11) })
            DropdownMenu(orderMenu, { orderMenu = false }) {
                listOf(false to "Terdekat", true to "Termurah").forEach { (cheap, label) -> DropdownMenuItem(text = { Txt(label) }, onClick = { state.cheapest = cheap; orderMenu = false }) }
            }
        }
    }

    if (!local && !consent) {
        Txt("Pencarian Google nonaktif. Ubah pilihan di Pengaturan → Izin & Privasi.", 13)
    }
    if (!local && consent && results.any { it.google != null }) GoogleMapsCredit()
    if (!local && consent && results.isEmpty() && state.status.label.isNotEmpty()) {
        Txt(state.status.label, 12)
        if (state.status == NearbyStatus.NetworkError || state.status == NearbyStatus.Empty) Row {
            TextButton(onClick={state.refresh()},enabled=state.status!=NearbyStatus.Loading) { Txt("Perbarui",12,true) }
            if (state.radius==2000) TextButton(onClick={state.expand()},enabled=state.status!=NearbyStatus.Loading) { Txt("Perluas ke 5 km",12,true) }
        }
    }
    if (results.isEmpty() && (simulated || state.community)) Txt("Belum ada tempat terdekat.", 12)
    val cards = results.take(max)
    cards.forEach { result -> key(result.place.id) {
        val entry = if (result.google == null) extras.recordFor(result.place) else null
        val picture by produceState<Bitmap?>(null, entry) { value = entry?.let { extras.photoFor(it) } }
        val metadata = result.google?.photo?.takeIf { !local && consent && state.googleAvailable && context.hasMapLocationPermission() }
        var visible by remember { mutableStateOf(false) }
        var googlePicture by remember(metadata) { mutableStateOf<Bitmap?>(null) }
        val latestMetadata by rememberUpdatedState(metadata)
        val resumed by lifecycle.currentStateFlow.collectAsState()
        // Scrolling away must not cancel an already dispatched thumbnail request.
        LaunchedEffect(metadata, resumed, photoRefresh) {
            if (metadata == null || googlePicture != null || !resumed.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
            repeat(2) { attempt ->
                if (attempt != 0) delay(1_200)
                snapshotFlow { visible }.first { it }
                googlePicture = loadGoogleCardPhoto(context, metadata) {
                    latestMetadata == metadata && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                }
                if (googlePicture != null) return@LaunchedEffect
            }
        }
        Surface(Modifier.fillMaxWidth().clickable(role = Role.Button) { onPlaceClick(result) }, shape = RoundedCornerShape(14.dp), color = Color.White) {
            Row(Modifier.heightIn(min = 74.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(78.dp, 74.dp).background(Color(0xFFDFF4E4)).onVisibilityChanged(minFractionVisible = 0.1f) { visible = it },
                    contentAlignment = Alignment.Center) {
                    val bitmap = googlePicture ?: picture
                    if (bitmap != null) Image(bitmap.asImageBitmap(), "Foto tempat", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Art(R.drawable.place_placeholder, Modifier.fillMaxSize(), "Ilustrasi tempat", ContentScale.Crop)
                }
                Column(Modifier.weight(1f).padding(horizontal = 9.dp, vertical = 6.dp)) {
                    Txt(result.place.name, 15, true, max = 2)
                    val rating = result.google?.rating
                    if (rating != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        NavGlyph(17, Color(0xFFA65306))
                        Spacer(Modifier.width(4.dp))
                        Txt("${java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("id-ID")).format(rating)} dari 5" + (result.google.ratings?.let { " ($it)" } ?: ""), 11)
                    }
                    else Txt(entry?.review ?: result.place.category.label, 11, max = 1)
                    Txt(result.google?.let { googlePriceLabel(it) } ?: priceLabel(extras,result.place), 12, true, Color(0xFF11663B))
                    Txt(distanceLabel(result.meters), 11)
                    if (googlePicture != null && metadata != null) GooglePhotoCredits(metadata)
                    result.google?.attributions.orEmpty().forEach { attribution ->
                        AndroidView(factory = { TextView(it).apply { textSize = 11f; movementMethod = LinkMovementMethod.getInstance() } },
                            update = { it.text = Html.fromHtml(attribution, Html.FROM_HTML_MODE_COMPACT) })
                    }
                }
            }
        }
        Gap(6)
    } }
    state.detailMessage?.let { message ->
        AlertDialog(onDismissRequest={state.detailMessage=null},text={Txt(message)},confirmButton={TextButton(onClick={state.detailMessage=null}){Txt("Tutup")}})
    }
}

@Composable private fun GoogleMapsCredit() {
    Text("Google Maps", fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, fontSize = 13.sp,
        color = Color(0xFF1F1F1F), maxLines = 1)
}

@Suppress("DEPRECATION")
@Composable private fun GooglePhotoCredits(metadata: PhotoMetadata) {
    val credits = remember(metadata) {
        val authors = metadata.authorAttributions?.asList().orEmpty().filter { it.name.isNotBlank() }
        if (authors.isNotEmpty()) buildAnnotatedString {
            authors.forEachIndexed { index, author ->
                if (index > 0) append(" · ")
                val url = author.uri?.takeIf { it.startsWith("https://", ignoreCase = true) }
                if (url == null) append(author.name) else withLink(LinkAnnotation.Url(url,
                    TextLinkStyles(style = SpanStyle(textDecoration = TextDecoration.Underline)))) { append(author.name) }
            }
        } else metadata.attributions?.takeIf { it.isNotBlank() }?.let { AnnotatedString.fromHtml(it) }
    }
    if (credits != null) Text(credits, fontSize = 11.sp, color = Color(0xFF1F1F1F))
}

internal fun googlePriceLabel(venue: GoogleVenue): String {
    val number=java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("id-ID"))
    return venue.range?.let { "Estimasi Rp${number.format(it.from)}" + (it.toExclusive?.let { high -> "–<Rp${number.format(high)}" } ?: "+") }
        ?: venue.level?.let { if (it==0) "Gratis menurut Google · Konfirmasi akses" else "Tingkat harga $it / 4" }
        ?: "Harga belum tersedia"
}
