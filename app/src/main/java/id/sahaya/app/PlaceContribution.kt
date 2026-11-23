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
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    val point = RestPoint(lat, lon)
    val isSample = simulated || place?.id?.startsWith("demo:") == true
    val unsupported = when {
        place != null && isSample && !place.id.startsWith("demo:") -> "Keluar dari simulasi untuk mengubah tempat asli."
        place != null && !simulated && isSample -> "Buka simulasi untuk mengubah tempat contoh."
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
    var consent by remember(place?.id, simulated) { mutableStateOf(false) }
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
    val canSave = !busy && !showPriceError && (!editingNew || point.valid && consent)
    val duplicate = if (editingNew && !isSample && point.valid && name.isNotBlank())
        nearby.firstOrNull { it.id != id && it.name.equals(name.trim(), ignoreCase = true) &&
            FloatArray(1).also { result -> Location.distanceBetween(lat, lon, it.latitude, it.longitude, result) }[0] <= 100 }
    else null
    val payload = RestPayload(name.trim(), type, point, facilities, price, review.trim())
    val persist: (Boolean) -> Unit = { send ->
        val target = if (editingNew) BogorPlace(id, (if (isSample && place == null) "Contoh · " else "") +
            name.trim().ifBlank { type.label }, type, lat, lon, null) else checkNotNull(place)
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
                // The persisted draft is also the local receipt for this proposal.
                onDismiss()
            } else {
                busy = false
                if (saved && !send) onDismiss()
            }
        }
    }
    if (pickingPin) {
        RestPinPicker(point.takeIf { it.valid }, { lat = it.lat; lon = it.lon; consent = false; pickingPin = false },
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
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (place == null) "Tambah tempat" else "Kontribusi tempat") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when {
                    isSample -> "Mode Contoh · Tidak disimpan setelah aplikasi ditutup."
                    local?.submitted == true -> "Sudah diajukan · perubahan di sini hanya tersimpan di HP."
                    editingNew && community != null -> "Draf dan foto tetap di HP. Usulan baru publik setelah 5 konfirmasi driver pilot."
                    else -> "Hanya disimpan di perangkat ini."
                })
                if (editingNew) {
                    OutlinedTextField(name, { name = it.take(80) }, label = { Text("Nama tempat") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Kategori")
                    Column {
                        PlaceCategory.entries.forEach { option ->
                            FilterChip(selected = option == type, onClick = { type = option }, label = { Text(option.label) })
                        }
                    }
                    if (!isSample) TextButton(enabled = !busy, onClick = { pickingPin = true }) {
                        Text(if (point.valid) "Ubah titik di peta" else "Pilih titik di peta")
                    }
                    if (point.valid) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = consent, enabled = !busy, onCheckedChange = { consent = it })
                        Text(if (isSample) "Gunakan titik contoh ini." else "Gunakan titik lokasi ini untuk tempat umum (bukan rumah atau alamat pelanggan).")
                    }
                    if (point.valid) Text(String.format(Locale.forLanguageTag("id-ID"), "Titik tempat: %.5f; %.5f", point.lat, point.lon),
                        style = MaterialTheme.typography.bodySmall)
                    if (duplicate != null) {
                        Text("Tempat dengan nama sama sudah ada di dekat titik ini.")
                        TextButton(enabled = !busy, onClick = { onExisting(duplicate) }) { Text("Tambahkan info fasilitas") }
                    }
                } else Text("${checkNotNull(place).name} · ${place.category.label}")
                Text("Fasilitas")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RestFacility.entries.forEach { facility ->
                        FilterChip(facility in facilities, onClick = {
                            facilityKeys = ArrayList(if (facility in facilities) facilityKeys - facility.key else facilityKeys + facility.key)
                        }, label = { Text(facility.label) }, enabled = !busy)
                    }
                }
                OutlinedTextField(min, { min = it.take(19) }, label = { Text("Harga minimum (Rp)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = showPriceError, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(max, { max = it.take(19) }, label = { Text("Harga maksimum (Rp)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = showPriceError, modifier = Modifier.fillMaxWidth())
                Text(if (showPriceError) "Isi kedua harga, dengan maksimum tidak lebih kecil dari minimum."
                    else "Opsional. Masukkan 0 untuk gratis.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(review, { review = it.take(240) }, label = { Text("Ulasan singkat (opsional)") },
                    minLines = 2, maxLines = 3, modifier = Modifier.fillMaxWidth())
                shownPhoto?.let { PlacePhoto(it, "Pratinjau foto tempat") }
                TextButton(enabled = !busy, onClick = {
                    try { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                    catch (_: android.content.ActivityNotFoundException) { message = "Pemilih foto belum tersedia." }
                }) { Text(if (shownPhoto == null) "Pilih foto (opsional)" else "Ganti foto") }
                if (shownPhoto != null) TextButton(enabled = !busy,
                    onClick = { replacement = null; removePhoto = true }) { Text("Hapus foto") }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (editingNew && !isSample && community != null) TextButton(enabled = canSave && payload.valid && duplicate == null,
                onClick = { confirmSend = true }) { Text(if (busy) "Memproses…" else "Ajukan tempat") }
            else TextButton(enabled = canSave, onClick = { persist(false) }) { Text(if (editingNew) "Simpan draf" else "Simpan info") }
        },
        dismissButton = { Row {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Batal") }
            if (editingNew && !isSample && community != null) TextButton(enabled = canSave, onClick = { persist(false) }) { Text("Simpan draf") }
        } },
    )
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
                if (photo != null) PlacePhoto(checkNotNull(photo), if (sample) "Foto contoh" else "Foto kontribusi lokal")
                else if (sample) Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                    Box(Modifier.fillMaxWidth().sizeIn(minHeight = 60.dp), contentAlignment = Alignment.Center) {
                        Text("Placeholder foto contoh")
                    }
                } else Text("Belum ada foto lokal.")
                Text(priceLabel(extras, target), style = MaterialTheme.typography.titleSmall)
                Text(when {
                    local?.review == null -> "Belum ada ulasan lokal."
                    sample && local.review.startsWith("Contoh ulasan:") -> local.review
                    sample -> "Contoh ulasan: ${local.review}"
                    else -> "Ulasan kontribusi lokal: ${local.review}"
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
