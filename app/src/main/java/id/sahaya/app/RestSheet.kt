package id.sahaya.app

import android.graphics.Bitmap
import android.location.Location
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal fun formatRestClock(millis: Long): String {
    val totalSeconds = (millis / 1_000L).coerceAtLeast(0L)
    val h = totalSeconds / 3600L
    val m = (totalSeconds % 3600L) / 60L
    val s = totalSeconds % 60L
    return "%02d : %02d : %02d".format(h, m, s)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun RestSheet(
    item: ReminderEvent,
    suggestions: List<PlaceDistance>,
    origin: Location? = null,
    extras: PlaceExtrasStore? = null,
    choose: (PlaceDistance) -> Unit,
    openMap: () -> Unit,
    pause: () -> Unit,
    close: () -> Unit,
) {
    val context = LocalContext.current
    val ordered = remember(suggestions) {
        val ranked = restSuggestions(
            suggestions.map { RankedPlace(it.place.id, it.meters, it.google?.range, it.google?.level) }
        )
        val byId = suggestions.associateBy { it.place.id }
        ranked.mapNotNull { byId[it.id] }.ifEmpty { suggestions.take(2) }.take(2)
    }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Art(R.drawable.v3_tired_driver, Modifier.size(width = 104.dp, height = 74.dp))
                Txt(
                    formatRestClock(item.durationMillis.coerceAtLeast(TRIP_REST_MS)),
                    32,
                    true,
                    Color(0xFF1A2E22),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt("⚠️", 18)
                    Txt("Bahaya Kelelahan!", 20, true, Color(0xFFC94A29))
                }
                Txt("Sudah berkendara lebih dari 3 jam tanpa istirahat.", 14, color = Color(0xFF2F4035))
            }
            Txt("Rekomendasi Terdekat & Termurah", 16, true, Color(0xFF1A2E22))
            if (ordered.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OnboardingFog,
                    border = BorderStroke(1.dp, Color(0xFFD7E4D9)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Txt("Belum ada saran tempat di sekitar.", 13, color = Color(0xFF4F6255), modifier = Modifier.weight(1f))
                        TextButton(onClick = { close(); openMap() }) { Txt("Buka Peta", 13, true, OnboardingGreen) }
                    }
                }
            } else {
                ordered.forEachIndexed { index, place ->
                    val tag = if (index == 0) "(Terdekat)" else "(Termurah)"
                    val priceText = place.google?.range?.let { formatRupiahRange(it) }
                        ?: place.google?.level?.let { priceLevelLabel(it) }
                        ?: extras?.priceRange(place.place.id)
                    val facilityText = extras?.facilitiesLabel(place.place.id)
                        ?: when (place.place.category) {
                            PlaceCategory.Food -> "Makan · Teduh"
                            PlaceCategory.Coffee -> "Ngopi · Teduh"
                            PlaceCategory.Shop -> "Toko · Parkir"
                            PlaceCategory.Toilet -> "Toilet · Parkir"
                        }
                    var photo by remember(place.place.id) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(place.place.id) {
                        val meta = place.google?.photo
                        if (meta != null) photo = loadGoogleCardPhoto(context, meta) { true }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { close(); choose(place) },
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFDCE5DF)),
                        shadowElevation = 2.dp,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(OnboardingFog),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (photo != null) {
                                    Image(
                                        photo!!.asImageBitmap(),
                                        contentDescription = place.place.name,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Art(R.drawable.place_placeholder, Modifier.fillMaxSize(), scale = ContentScale.Crop)
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Txt(
                                    "${place.place.name} $tag • ${distanceLabel(place.meters)}",
                                    13,
                                    true,
                                    Color(0xFF1A2E22),
                                    max = 2,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (!priceText.isNullOrBlank()) {
                                        Surface(color = Color(0xFFCFF1DB), shape = CircleShape) {
                                            Txt(priceText, 11, true, Color(0xFF14532D), modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), max = 1)
                                        }
                                    }
                                    Surface(color = Color(0xFFE9EEEB), shape = CircleShape) {
                                        Txt(facilityText, 11, false, Color(0xFF3E4E43), modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), max = 1)
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    close()
                                    if (!item.simulated) pause()
                                    openPlaceDirections(context, place.place, origin)
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF28B463), contentColor = Color.White),
                                modifier = Modifier.heightIn(min = 36.dp),
                            ) { Txt("Rute", 13, true, Color.White) }
                        }
                    }
                }
            }
            TextButton(
                onClick = close,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            ) { Txt("Lewati, Tetap Jalan", 15, true, Color(0xFF2F4035)) }
        }
    }
}

private fun formatRupiahRange(range: RupiahRange): String {
    fun shortRp(v: Long): String = if (v >= 1_000L) "Rp${v / 1_000L}rb" else "Rp$v"
    val end = range.toExclusive
    return if (end != null) "${shortRp(range.from)} - ${shortRp(end)}" else "Mulai ${shortRp(range.from)}"
}

private fun priceLevelLabel(level: Int): String = when (level) {
    0 -> "Gratis"
    1 -> "Terjangkau"
    2 -> "Menengah"
    3 -> "Agak mahal"
    else -> "Mahal"
}

private fun PlaceExtrasStore.priceRange(id: String): String? {
    val rec = records.firstOrNull { it.place.id == id } ?: return null
    val price = rec.price ?: return null
    fun shortRp(v: Long): String = if (v >= 1_000L) "Rp${v / 1_000L}rb" else "Rp$v"
    return if (price.max > price.min) "${shortRp(price.min)} - ${shortRp(price.max)}" else shortRp(price.min)
}

private fun PlaceExtrasStore.facilitiesLabel(id: String): String? {
    val rec = records.firstOrNull { it.place.id == id } ?: return null
    return rec.facilities.takeIf { it.isNotEmpty() }?.joinToString(" • ") { it.label }
}
