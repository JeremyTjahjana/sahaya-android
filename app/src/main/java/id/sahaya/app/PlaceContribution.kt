package id.sahaya.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.location.Location
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SheetGreen = Color(0xFF28B463)

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun PlaceContributionDialog(
    store: PlaceExtrasStore,
    place: BogorPlace?,
    latitude: Double,
    longitude: Double,
    simulated: Boolean,
    community: RestCommunity? = null,
    nearby: List<BogorPlace> = emptyList(),
    onExisting: (BogorPlace) -> Unit = {},
    onDismiss: () -> Unit,
) {
    var lat by rememberSaveable(place?.id, simulated) { mutableDoubleStateOf(latitude) }
    var lon by rememberSaveable(place?.id, simulated) { mutableDoubleStateOf(longitude) }
    var customPin by rememberSaveable(place?.id, simulated) { mutableStateOf(false) }
    val point = RestPoint(lat, lon)
    val isSample = simulated || place?.id?.startsWith("demo:") == true
    val unsupported = when {
        place != null && isSample && !place.id.startsWith("demo:") -> "Keluar dari simulasi untuk mengubah tempat asli."
        place != null && !simulated && isSample -> "Buka simulasi untuk mengubah tempat simulasi."
        else -> null
    }
    if (unsupported != null) {
        AlertDialog(onDismissRequest = onDismiss, title = { Text("Kontribusi tempat") }, text = { Text(unsupported) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } })
        return
    }

    val local = place?.let(store::recordFor)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(place?.id, simulated) { mutableStateOf(place?.name.orEmpty()) }
    val id = rememberSaveable(place?.id, simulated) { place?.id ?: "${if (isSample) "demo" else "local"}:${UUID.randomUUID()}" }
    var type by rememberSaveable(place?.id, simulated) { mutableStateOf(place?.category ?: PlaceCategory.Food) }
    var min by rememberSaveable(place?.id, simulated) { mutableStateOf(local?.price?.min?.toString().orEmpty()) }
    var max by rememberSaveable(place?.id, simulated) { mutableStateOf(local?.price?.max?.toString().orEmpty()) }
    var review by rememberSaveable(place?.id, simulated) { mutableStateOf(local?.review.orEmpty().take(240)) }
    var consent by remember(place?.id, simulated) { mutableStateOf(community == null) }
    var facilityKeys by rememberSaveable(place?.id, simulated) {
        mutableStateOf(ArrayList(local?.facilities.orEmpty().map { it.key }))
    }
    val facilities = RestFacility.entries.filter { it.key in facilityKeys }.toSet()
    var pickingPin by remember { mutableStateOf(false) }
    var confirmSend by remember { mutableStateOf(false) }
    var replacement by remember { mutableStateOf<Bitmap?>(null) }
    var removePhoto by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val oldPhoto by produceState<Bitmap?>(null, store, local) { value = local?.let { store.photoFor(it) } }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val decoded = withContext(Dispatchers.IO) { runCatching { decodePlacePhoto(context, uri) }.getOrNull() }
            if (decoded == null) message = "Foto tidak bisa dibuka. Coba foto lain."
            else { replacement = decoded; removePhoto = false; message = null }
            busy = false
        }
    }
    val price = parsePlacePrice(min, max)
    val showPriceError = (min.isNotBlank() || max.isNotBlank()) && (price == null || price.max > REST_PRICE_LIMIT)
    val shownPhoto = replacement ?: oldPhoto.takeUnless { removePhoto }
    val isDraft = place == null || place.id.startsWith("local:") && local?.submitted != true
    val editingNew = place == null || (isDraft && local?.isNew == true)
    val canSave = !busy && !showPriceError && (!editingNew || point.valid && (community == null || consent))
    val duplicate = if (editingNew && !isSample && point.valid && name.isNotBlank())
        nearby.firstOrNull { it.id != id && it.name.equals(name.trim(), ignoreCase = true) &&
            FloatArray(1).also { result -> Location.distanceBetween(lat, lon, it.latitude, it.longitude, result) }[0] <= 100 }
    else null
    val payload = RestPayload(name.trim(), type, point, facilities, price, review.trim())
    val persist: (Boolean) -> Unit = { send ->
        val target = if (editingNew) BogorPlace(id, name.trim().ifBlank { type.label }, type, lat, lon, null) else checkNotNull(place)
        val record = PlaceExtra(target, price, review.trim().ifBlank { null },
            isNew = place == null || local?.isNew == true, sample = isSample, facilities = facilities,
            submitted = local?.submitted == true)
        busy = true
        scope.launch {
            val saved = store.save(record, replacement, removePhoto)
            message = when {
                !saved -> "Draf belum tersimpan. Coba lagi."
                send && community != null -> submitRest(context, community, id.substringAfter(':'), payload)
                else -> null
            }
            if (saved && send && message == null) {
                store.save(record.copy(submitted = true), null, false)
                message = "Usulan terkirim · menunggu verifikasi. Foto tetap di HP."
                busy = false
                onDismiss()
            } else {
                busy = false
                if (saved && !send) onDismiss()
            }
        }
    }
    if (pickingPin) {
        RestPinPicker(point.takeIf { it.valid }, { lat = it.lat; lon = it.lon; customPin = true; consent = community == null; pickingPin = false },
            { pickingPin = false })
        return
    }
    if (confirmSend) {
        AlertDialog(onDismissRequest = { confirmSend = false }, title = { Text("Ajukan tempat umum?") },
            text = { Text("Nama, titik, fasilitas, harga dan catatan dikirim untuk diperiksa. Foto dan riwayat perjalanan tidak ikut.") },
            confirmButton = { TextButton(onClick = { confirmSend = false; persist(true) }) { Text("Ajukan") } },
            dismissButton = { TextButton(onClick = { confirmSend = false }) { Text("Kembali") } })
        return
    }
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Txt(if (place == null) "Tambah tempat" else "Kontribusi tempat", 24, true)
                Txt(when {
                    isSample -> "Tidak disimpan setelah aplikasi ditutup."
                    local?.submitted == true -> "Sudah diajukan · perubahan di sini hanya tersimpan di HP."
                    editingNew && community != null -> "Draf dan foto tetap di HP. Usulan baru publik setelah 5 konfirmasi driver pilot."
                    else -> "Hanya disimpan di perangkat ini."
                }, 13, color = Color(0xFF5D6B62))
            }
            if (editingNew) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt("Nama Tempat", 14, true)
                    OutlinedTextField(
                        name,
                        { name = it.take(80) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt("Kategori", 14, true)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PlaceCategory.entries.forEach { option ->
                            PlacePillChip(option.label, option == type, Modifier.weight(1f)) { type = option }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    NavGlyph(3, Color(0xFF1A2E22))
                    Spacer(Modifier.width(8.dp))
                    Txt(
                        when {
                            !point.valid -> "Lokasi belum dipilih"
                            customPin -> String.format(Locale.forLanguageTag("id-ID"), "%.4f, %.4f", point.lat, point.lon)
                            else -> "Lokasi Anda saat ini (otomatis)"
                        },
                        13,
                        modifier = Modifier.weight(1f),
                    )
                    if (!isSample) TextButton(
                        enabled = !busy,
                        onClick = { pickingPin = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Txt(if (point.valid) "Ubah titik di peta" else "Pilih titik di peta", 13, true, SheetGreen)
                    }
                }
                if (point.valid && community != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = consent, enabled = !busy, onCheckedChange = { consent = it })
                    Txt("Gunakan titik lokasi ini untuk tempat umum (bukan rumah atau alamat pelanggan).", 12)
                }
                if (duplicate != null) {
                    Txt("Tempat dengan nama sama sudah ada di dekat titik ini.", 12, color = Color(0xFF9A2D22))
                    TextButton(enabled = !busy, onClick = { onExisting(duplicate) }) { Txt("Tambahkan info fasilitas", 13, true, SheetGreen) }
                }
            } else {
                Txt("${checkNotNull(place).name} · ${place.category.label}", 15, true)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Fasilitas", 14, true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RestFacility.entries.forEach { facility ->
                        PlacePillChip(facility.label, facility in facilities, Modifier.weight(1f), enabled = !busy) {
                            facilityKeys = ArrayList(if (facility in facilities) facilityKeys - facility.key else facilityKeys + facility.key)
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Txt("Estimasi Harga", 14, true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        min,
                        { min = it.take(19) },
                        placeholder = { Txt("Harga minimum (Rp)", 12, color = Color(0xFF7B8780)) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = showPriceError,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        max,
                        { max = it.take(19) },
                        placeholder = { Txt("Harga maksimum (Rp)", 12, color = Color(0xFF7B8780)) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = showPriceError,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showPriceError) {
                    Txt("Isi kedua harga, dengan maksimum tidak lebih kecil dari minimum.", 11, color = Color(0xFF9A2D22))
                }
            }
            OutlinedTextField(
                review,
                { review = it.take(240) },
                label = { Txt("Ulasan singkat", 12, color = Color(0xFF5D6B62)) },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            shownPhoto?.let { PlacePhoto(it, "Pratinjau foto tempat") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !busy, onClick = {
                    try { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                    catch (_: android.content.ActivityNotFoundException) { message = "Pemilih foto belum tersedia." }
                }) { Txt(if (shownPhoto == null) "Pilih foto" else "Ganti foto", 13, true, SheetGreen) }
                if (shownPhoto != null) TextButton(enabled = !busy,
                    onClick = { replacement = null; removePhoto = true }) { Txt("Hapus foto", 13, true, Color(0xFF9A2D22)) }
            }
            message?.let { Txt(it, 12, color = Color(0xFF9A2D22)) }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    TextButton(enabled = !busy, onClick = onDismiss) {
                        Txt("Batal", 15, true, SheetGreen)
                    }
                }
                if (editingNew && !isSample && community != null) {
                    Button(
                        enabled = canSave && payload.valid && duplicate == null,
                        onClick = { confirmSend = true },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = SheetGreen, contentColor = Color.White),
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp),
                    ) { Txt(if (busy) "Memproses…" else "Ajukan tempat", 15, true, Color.White) }
                } else {
                    Button(
                        enabled = canSave,
                        onClick = { persist(false) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = SheetGreen, contentColor = Color.White),
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp),
                    ) { Txt(if (editingNew) "Simpan Draf" else "Simpan Info", 15, true, Color.White) }
                }
            }
            if (editingNew && !isSample && community != null) {
                TextButton(enabled = canSave, onClick = { persist(false) }, modifier = Modifier.align(Alignment.End)) {
                    Txt("Simpan Draf Lokal", 13, true, SheetGreen)
                }
            }
        }
    }
}

@Composable
private fun PlacePillChip(label: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        modifier = modifier.heightIn(min = 40.dp).clickable(enabled = enabled, onClick = onClick),
        shape = CircleShape,
        color = if (selected) SheetGreen else Color.White,
        border = if (selected) null else BorderStroke(1.dp, Color(0xFF9EA6A1)),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Txt(label, 13, selected, if (selected) Color.White else Color(0xFF1A2E22), max = 1)
        }
    }
}

@Composable internal fun PlaceDetailsDialog(
    place: PlaceDistance,
    extras: PlaceExtrasStore,
    location: Location?,
    onDismiss: () -> Unit,
    onContribute: () -> Unit,
) {
    val context = LocalContext.current
    val target = place.place
    val local = extras.recordFor(target)
    val sample = local?.sample == true
    val canOpenLink = !sample && !target.id.startsWith("local:")
    val photo by produceState<Bitmap?>(null, extras, local) { value = local?.let { extras.photoFor(it) } }
    var linkUnavailable by remember(target.id) { mutableStateOf(false) }
    val number = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
        maximumFractionDigits = if (place.meters < 1000) 0 else 1
    }
    val distance = if (place.meters < 1000) "${number.format(place.meters)} m" else "${number.format(place.meters / 1000)} km"
    AlertDialog(onDismissRequest = onDismiss, title = { Text(target.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${target.category.label} · Jarak perkiraan $distance")
                target.address?.let { Text(it) }
                if (photo != null) PlacePhoto(checkNotNull(photo), "Foto tempat")
                else Text("Belum ada foto lokal.")
                Text(priceLabel(extras, target), style = MaterialTheme.typography.titleSmall)
                Text(when {
                    local?.review == null -> "Belum ada ulasan lokal."
                    else -> local.review
                })
                if (target.category == PlaceCategory.Toilet && !sample) Text("Akses, biaya, dan jam buka belum dikonfirmasi.")
                if (canOpenLink) TextButton(onClick = { linkUnavailable = !openPlaceLink(context, target, location) }) {
                    Text(if (target.category == PlaceCategory.Toilet) "Petunjuk jalan" else "Lihat ulasan di Google Maps")
                }
                if (linkUnavailable) Text("Google Maps atau browser belum tersedia di perangkat.")
            }
        },
        confirmButton = { TextButton(onClick = onContribute) { Text("Kontribusi") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Tutup") } },
    )
}

@Composable private fun PlacePhoto(photo: Bitmap, description: String) {
    Image(photo.asImageBitmap(), contentDescription = description,
        modifier = Modifier.fillMaxWidth().height(112.dp), contentScale = ContentScale.Fit)
}

private fun decodePlacePhoto(context: Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    val limit = 1024
    if (Build.VERSION.SDK_INT >= 28) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > limit) {
                val scale = limit.toDouble() / longest
                decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1))
            }
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsStream = resolver.openInputStream(uri) ?: return null
    boundsStream.use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outHeight, options.outWidth) / options.inSampleSize > limit) options.inSampleSize *= 2
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}
