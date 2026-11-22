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
    onDismiss: () -> Unit,
) {
    // Freeze the location being consented to when the dialog opens.
    val point = remember(place?.id, simulated) { latitude to longitude }
    val isSample = simulated || place?.id?.startsWith("demo:") == true
    val unsupported = when {
        place != null && isSample && !place.id.startsWith("demo:") -> "Keluar dari simulasi untuk mengubah tempat asli."
        place != null && !simulated && isSample -> "Buka simulasi untuk mengubah tempat contoh."
        place == null && (point.first !in -90.0..90.0 || point.second !in -180.0..180.0) ->
            "Lokasi belum tersedia. Nyalakan lokasi lalu coba lagi."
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
    var name by rememberSaveable(place?.id, simulated) { mutableStateOf("") }
    var type by rememberSaveable(place?.id, simulated) { mutableStateOf(place?.category ?: PlaceCategory.Food) }
    var min by rememberSaveable(place?.id, simulated) { mutableStateOf(local?.price?.min?.toString().orEmpty()) }
    var max by rememberSaveable(place?.id, simulated) { mutableStateOf(local?.price?.max?.toString().orEmpty()) }
    var review by rememberSaveable(place?.id, simulated) { mutableStateOf(local?.review.orEmpty().take(240)) }
    var consent by remember(place?.id, simulated) { mutableStateOf(false) }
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
    val showPriceError = (min.isNotBlank() && max.isNotBlank() && price == null)
    val shownPhoto = replacement ?: oldPhoto.takeUnless { removePhoto }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (place == null) "Tambah tempat" else "Kontribusi tempat") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (isSample) "Mode Contoh · Tidak disimpan setelah aplikasi ditutup."
                    else "Hanya disimpan di perangkat ini. Tidak dikirim atau dipublikasikan.")
                if (place == null) {
                    OutlinedTextField(name, { name = it.take(80) }, label = { Text("Nama tempat (opsional)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Kategori")
                    Column {
                        PlaceCategory.entries.forEach { option ->
                            FilterChip(selected = option == type, onClick = { type = option }, label = { Text(option.label) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = consent, onCheckedChange = { consent = it })
                        Text(if (isSample) "Gunakan titik contoh ini." else "Gunakan titik lokasi ini untuk tempat umum (bukan rumah atau alamat pelanggan).")
                    }
                    Text(String.format(Locale.forLanguageTag("id-ID"), "Titik yang dipakai: %.5f; %.5f", point.first, point.second),
                        style = MaterialTheme.typography.bodySmall)
                } else Text("${place.name} · ${place.category.label}")
                OutlinedTextField(min, { min = it.take(19) }, label = { Text("Harga minimum (Rp)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = showPriceError, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(max, { max = it.take(19) }, label = { Text("Harga maksimum (Rp)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = showPriceError, modifier = Modifier.fillMaxWidth())
                Text(if (showPriceError) "Isi harga dengan angka bulat; maksimum tidak boleh lebih kecil."
                    else "Masukkan 0 untuk gratis.", style = MaterialTheme.typography.bodySmall)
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
            TextButton(enabled = !busy && price != null && (place != null || consent), onClick = {
                val validPrice = price ?: return@TextButton
                if (place == null && !consent) return@TextButton
                val sampleName = if (isSample) "Contoh · " else ""
                val target = place ?: BogorPlace("${if (isSample) "demo" else "local"}:${UUID.randomUUID()}",
                    sampleName + name.trim().ifBlank { type.label }, type, point.first, point.second, null)
                busy = true
                scope.launch {
                    val saved = store.save(PlaceExtra(target, validPrice, review.trim().ifBlank { null },
                        isNew = place == null || local?.isNew == true, sample = isSample), replacement, removePhoto)
                    busy = false
                    if (saved) onDismiss() else message = "Kontribusi belum tersimpan. Coba lagi."
                }
            }) { Text(if (busy) "Memproses…" else "Simpan lokal") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Batal") } },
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
