package id.sahaya.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate

@Composable internal fun FatigueQaEntry(legacyActive: Boolean) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, modifier = Modifier.testTag("qa-entry")) { Text("Uji Skor Lelah") }
    if (open) {
        if (legacyActive) AlertDialog(onDismissRequest = { open = false }, title = { Text("Tutup joystick terlebih dahulu") },
            text = { Text("Nonaktifkan switch di Pengaturan untuk membuka alat ini.") },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Kembali") } })
        else Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) { FatigueQaForm { open = false } }
        }
    }
}
@Composable internal fun FatigueQaForm(exit: () -> Unit) {
    var date by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var complete by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf(emptyList<QaActivity>()) }
    var nextId by remember { mutableIntStateOf(0) }
    var weatherDate by remember { mutableStateOf("") }
    val weather = remember { mutableStateMapOf<QaWeatherHour, QaWeatherFields>() }
    var errors by remember { mutableStateOf(emptyMap<String, String>()) }
    var input by remember { mutableStateOf<FatigueInput?>(null) }
    var result by remember { mutableStateOf<FatigueResult?>(null) }
    var preview by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf(false) }
    var daily by remember { mutableStateOf(false) }
    var map by remember { mutableStateOf(false) }
    var point by remember { mutableStateOf<QaPoint?>(null) }
    var anchor by remember { mutableStateOf<QaAnchor?>(null) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !context.hasPreciseLocation()) {
                if (point == anchor?.point) point = null
                anchor = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun edited() { result = null; input = null; errors = emptyMap() }
    fun reset() {
        date = ""; time = ""; rows = emptyList(); complete = false; weather.clear(); weatherDate = ""
        point = null; anchor = null; edited()
    }
    BackHandler { when { map -> map = false; daily -> daily = false; detail -> detail = false; preview -> preview = false; else -> exit() } }
    if (map) {
        FatigueQaMap(anchor, point, { a, p -> anchor = a; point = p; map = false }, { map = false })
        return
    }
    if (daily && result != null) {
        val captured = input!!
        val readings = (captured.rides.orEmpty().map { it.end } + captured.breaks.map { it.span.end } + captured.at)
            .filter { it <= captured.at }.distinct().sorted().takeLast(4).map { fatigueScore(captured.copy(at = it)) }
        FatigueDailyScreen(captured.at.atZone(FATIGUE_WIB).toLocalDate(), result, readings) { daily = false }
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (preview && result != null) {
            TextButton(onClick = { preview = false }) { Text("Kembali") }
            Txt("Skor lelah", 24, true)
            FatigueScoreBadge(result!!) { detail = true }
            Button(onClick = { daily = true }) { Text("Lihat ringkasan hari ini") }
        } else {
            Txt("Uji Skor Lelah", 24, true)
            Text("Isian hanya berlaku selama layar ini terbuka. Waktu dalam WIB.")
            TextButton(onClick = exit) { Text("Keluar") }
            Txt("Waktu hitung", 18, true)
            QaField(date, { date = it; edited() }, "Tanggal (uuuu-MM-dd)", "qa-date", errors["at"])
            QaField(time, { time = it; edited() }, "Jam (HH:mm)", "qa-time", errors["at"])
            for ((kind, label) in listOf("sleep" to "Tidur", "ride" to "Berkendara", "rest" to "Rehat")) {
                Txt(label, 18, true)
                if (kind == "ride") Row {
                    Checkbox(complete, { complete = it; edited() }); Text("Catatan perjalanan lengkap", Modifier.padding(top = 12.dp))
                }
                rows.filter { it.kind == kind }.forEach { row ->
                    key(row.id) {
                        fun update(value: QaActivity) { rows = rows.map { if (it.id == row.id) value else it }; edited() }
                        Text("$label ${row.id + 1}")
                        QaField(row.startDate, { update(row.copy(startDate = it)) }, "Tanggal mulai", "qa-$kind-${row.id}-start-date", errors["${row.id}-start"])
                        QaField(row.startTime, { update(row.copy(startTime = it)) }, "Jam mulai", "qa-$kind-${row.id}-start-time", errors["${row.id}-start"])
                        QaField(row.endDate, { update(row.copy(endDate = it)) }, "Tanggal akhir", "qa-$kind-${row.id}-end-date", errors["${row.id}-end"])
                        QaField(row.endTime, { update(row.copy(endTime = it)) }, "Jam akhir", "qa-$kind-${row.id}-end-time", errors["${row.id}-end"])
                        if (kind != "ride") Row {
                            Checkbox(row.selected, { update(row.copy(selected = it)) })
                            Text(if (kind == "sleep") "Tidur utama" else "Dikonfirmasi", Modifier.padding(top = 12.dp))
                        }
                        TextButton(onClick = { rows = rows.filter { it.id != row.id }; edited() }) { Text("Hapus $label ${row.id + 1}") }
                        HorizontalDivider()
                    }
                }
                TextButton(onClick = { rows = rows + QaActivity(nextId++, kind); edited() }) { Text("Tambah $label") }
            }
            Txt("Cuaca per jam", 18, true)
            QaField(weatherDate, { weatherDate = it }, "Tanggal cuaca (uuuu-MM-dd)", "qa-weather-date")
            val day = runCatching { LocalDate.parse(weatherDate) }.getOrNull()
            if (day == null) Text("Pilih tanggal untuk mengisi 24 jam. Isian tanggal lain tetap tersimpan.")
            else for (hour in 0..23) {
                val key = QaWeatherHour(day, hour)
                val fields = weather[key] ?: QaWeatherFields()
                val hh = hour.toString().padStart(2, '0')
                Text("$hh.00–${((hour + 1) % 24).toString().padStart(2, '0')}.00${if (hour == 23) " (+1 hari)" else ""}")
                QaField(fields.t, { weather[key] = fields.copy(t = it); edited() }, "Suhu (°C)", "qa-weather-$day-$hh-t", errors["$day-$hour-t"])
                QaField(fields.rh, { weather[key] = fields.copy(rh = it); edited() }, "Kelembapan (%)", "qa-weather-$day-$hh-rh", errors["$day-$hour-rh"])
            }
            TextButton(onClick = { map = true }) { Text("Titik peta") }
            if (point != null) Text("Titik pilihan tersimpan selama sesi ini.")
            Button(onClick = {
                val parsed = qaCalculate(date, time, rows, complete, weather.toMap())
                errors = parsed.errors; input = parsed.input; result = parsed.input?.let(::fatigueScore)
            }, modifier = Modifier.fillMaxWidth().testTag("qa-calculate")) { Text("Hitung") }
            result?.let {
                Text("Skor · ${it.parts.score ?: "—"}/100", Modifier.testTag("qa-output"))
                Text("Total mentah · ${it.parts.total ?: "—"}")
                Text("Tidur ${it.parts.sleep ?: "—"} · Terjaga ${it.parts.awake ?: "—"} · Jam ${it.parts.clock}")
                Text("Berkendara ${it.parts.rideLong ?: "—"} + ${it.parts.rideShort ?: "—"} · Panas ${it.parts.heat ?: "—"}")
                if (it.parts.score == null) Text("Data belum lengkap")
            }
            Button(onClick = { preview = true }, enabled = result != null, modifier = Modifier.testTag("qa-preview")) { Text("Lihat hasil") }
            TextButton(onClick = { reset() }, modifier = Modifier.testTag("qa-reset")) { Text("Reset") }
        }
    }
    if (detail && result != null) FatigueDetailSheet(result!!, input!!.breaks, { detail = false }, { detail = false; daily = true })
}
@Composable private fun QaField(value: String, change: (String) -> Unit, label: String, tag: String, error: String? = null) {
    OutlinedTextField(value, change, label = { Text(label) }, singleLine = true,
        isError = error != null, supportingText = error?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth().testTag(tag))
}
