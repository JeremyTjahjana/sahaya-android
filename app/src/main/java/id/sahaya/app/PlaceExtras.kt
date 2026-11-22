package id.sahaya.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.io.IOException
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class PlacePrice(val min: Long, val max: Long)

internal fun parsePlacePrice(min: String, max: String): PlacePrice? {
    fun rupiah(value: String): Long? = value.trim()
        .takeIf { it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } }?.toLongOrNull()
    val lower = rupiah(min) ?: return null
    val upper = rupiah(max) ?: return null
    return if (lower <= upper) PlacePrice(lower, upper) else null
}

internal fun sortByPrice(items: List<PlaceDistance>, price: (BogorPlace) -> PlacePrice?): List<PlaceDistance> =
    items.map { it to price(it.place) }.sortedWith(
        compareBy<Pair<PlaceDistance, PlacePrice?>> { it.second == null }
            .thenBy { it.second?.min }.thenBy { it.second?.max }
            .thenBy { it.first.meters }.thenBy { it.first.place.id }
    ).map { it.first }

internal data class PlaceExtra(
    val place: BogorPlace, val price: PlacePrice, val review: String?, val isNew: Boolean,
    val photoName: String? = null, val sample: Boolean = false,
)

private val demoRecords = listOf(
    PlaceExtra(BogorPlace("demo:warung", "Contoh · Warung Singgah", PlaceCategory.Food, -6.598, 106.804, null),
        PlacePrice(12000, 20000), "Contoh ulasan: Ada tempat duduk untuk istirahat.", true, sample = true),
    PlaceExtra(BogorPlace("demo:kedai", "Contoh · Kedai Rehat", PlaceCategory.Food, -6.6, 106.807, null),
        PlacePrice(8000, 15000), "Contoh ulasan: Makanan tersedia untuk dibawa pulang.", true, sample = true),
    PlaceExtra(BogorPlace("demo:toko", "Contoh · Toko Persinggahan", PlaceCategory.Shop, -6.596, 106.808, null),
        PlacePrice(5000, 18000), "Contoh ulasan: Ada minuman dan camilan.", true, sample = true),
    PlaceExtra(BogorPlace("demo:toilet", "Contoh · Toilet Singgah", PlaceCategory.Toilet, -6.599, 106.805, null),
        PlacePrice(2000, 2000), "Contoh ulasan: Toilet mudah ditemukan.", true, sample = true),
)
internal val demoPlaces = demoRecords.map { it.place }

internal class PlaceExtrasStore(context: Context) {
    private val photosDir = File(context.noBackupFilesDir, "place-photos")
    private val index = AtomicFile(File(context.noBackupFilesDir, "place-extras.json"))
    private val lock = Mutex()
    private var sampleEdits by mutableStateOf<List<PlaceExtra>>(emptyList())
    private val samplePhotos = mutableMapOf<String, Bitmap>()
    var records by mutableStateOf<List<PlaceExtra>>(emptyList())
        private set

    internal suspend fun load() = lock.withLock {
        readRecords()?.let { records = it }
    }

    fun recordFor(place: BogorPlace): PlaceExtra? = if (place.id.startsWith("demo:")) {
        sampleEdits.firstOrNull { it.place.id == place.id } ?: demoRecords.firstOrNull { it.place.id == place.id }
    } else records.firstOrNull { it.place.id == place.id }

    fun contributedPlaces(simulated: Boolean = false): List<BogorPlace> =
        records.filter { it.isNew }.map { it.place } + if (simulated) {
            (sampleEdits + demoRecords).distinctBy { it.place.id }.map { it.place }
        } else emptyList()

    suspend fun photoFor(record: PlaceExtra): Bitmap? = if (record.sample) samplePhotos[record.place.id]
        else record.photoName?.let { name -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(File(photosDir, name).path) } }

    suspend fun save(record: PlaceExtra, photo: Bitmap?, removePhoto: Boolean): Boolean =
        withContext(NonCancellable) {
            lock.withLock {
                if (record.sample) {
                    if (photo != null) samplePhotos[record.place.id] = photo
                    else if (removePhoto) samplePhotos.remove(record.place.id)
                    val photoVersion = when {
                        photo != null -> UUID.randomUUID().toString()
                        removePhoto -> null
                        else -> recordFor(record.place)?.photoName
                    }
                    sampleEdits = sampleEdits.filterNot { it.place.id == record.place.id } + record.copy(photoName = photoVersion)
                    return@withLock true
                }
                val current = readRecords() ?: return@withLock false
                val oldPhoto = current.firstOrNull { it.place.id == record.place.id }?.photoName
                val persisted = withContext(Dispatchers.IO) {
                    persist(current, record, photo, oldPhoto, removePhoto)
                } ?: return@withLock false
                records = persisted
                true
            }
        }

    private suspend fun readRecords(): List<PlaceExtra>? = withContext(Dispatchers.IO) {
        runCatching {
            val data = try {
                JSONArray(index.readFully().toString(Charsets.UTF_8))
            } catch (error: java.io.FileNotFoundException) {
                if (index.baseFile.exists()) throw error else JSONArray()
            }
            List(data.length()) { index -> data.getJSONObject(index).toPlaceExtra() }
        }.getOrNull()
    }

    private fun persist(
        current: List<PlaceExtra>, record: PlaceExtra, photo: Bitmap?, oldPhoto: String?, removePhoto: Boolean,
    ): List<PlaceExtra>? {
        val added = photo?.let { File(photosDir, "${UUID.randomUUID()}.jpg") }
        return try {
            if (added != null) {
                photosDir.mkdirs()
                added.outputStream().use { stream ->
                    if (!checkNotNull(photo).compress(Bitmap.CompressFormat.JPEG, 85, stream)) throw IOException()
                    stream.fd.sync()
                }
            }
            val next = current.filterNot { it.place.id == record.place.id } +
                record.copy(photoName = added?.name ?: oldPhoto.takeUnless { removePhoto })
            val bytes = JSONArray(next.map { it.toJson() }).toString().toByteArray(Charsets.UTF_8)
            val stream = index.startWrite()
            try {
                stream.write(bytes)
                index.finishWrite(stream)
            } catch (error: IOException) {
                index.failWrite(stream)
                throw error
            }
            if (oldPhoto != null && (added != null || removePhoto)) File(photosDir, oldPhoto).delete()
            next
        } catch (_: IOException) {
            added?.delete()
            null
        }
    }
}

private fun PlaceExtra.toJson() = JSONObject().apply {
    put("id", place.id); put("name", place.name); put("category", place.category.name)
    put("lat", place.latitude); put("lon", place.longitude); put("address", place.address)
    put("min", price.min); put("max", price.max); put("review", review)
    put("isNew", isNew); put("photo", photoName)
}

private fun JSONObject.toPlaceExtra(): PlaceExtra {
    fun optional(key: String) = if (isNull(key)) null else getString(key)
    return PlaceExtra(
        BogorPlace(getString("id"), getString("name"), PlaceCategory.valueOf(getString("category")),
            getDouble("lat"), getDouble("lon"), optional("address")),
        PlacePrice(getLong("min"), getLong("max")), optional("review"), getBoolean("isNew"), optional("photo"),
    )
}

@Composable internal fun rememberPlaceExtras(): PlaceExtrasStore {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { PlaceExtrasStore(context) }
    LaunchedEffect(store) { store.load() }
    return store
}

internal fun sortByPrice(items: List<PlaceDistance>, extras: PlaceExtrasStore): List<PlaceDistance> =
    sortByPrice(items) { extras.recordFor(it)?.price }

internal fun priceLabel(extras: PlaceExtrasStore, place: BogorPlace): String {
    val entry = extras.recordFor(place) ?: return "Belum ada data harga"
    val rupiah = NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID"))
    val range = if (entry.price.min == entry.price.max) "Rp${rupiah.format(entry.price.min)}"
        else "Rp${rupiah.format(entry.price.min)}–Rp${rupiah.format(entry.price.max)}"
    return if (entry.sample) "Contoh harga · $range" else "Harga kontribusi lokal · $range"
}
