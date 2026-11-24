package id.sahaya.app

import android.Manifest
import android.content.*
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import java.time.format.DateTimeFormatter
import java.text.NumberFormat
import java.util.Locale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

internal fun tripLines(points: List<TripPoint>): List<List<Pair<Double,Double>>> =
    points.groupBy { Triple(it.shift,it.day,it.segment) }.values.map { group -> group.map { it.lat to it.lon } }

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun TripPerformance(prefs: SharedPreferences, info: (String)->Unit, location: android.location.Location? = null,
    selectedDate: String? = null, selectDate: (String?) -> Unit = {}, onSummary: (LocalDate) -> Unit = {}) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val sim by DevSimulation.state.collectAsState()
    val tracking by DriveTracking.status.collectAsState()
    var enabled by remember { mutableStateOf(prefs.getBoolean(TRACKING_ENABLED,false)) }
    var paused by remember { mutableStateOf(prefs.getBoolean(TRACKING_PAUSED,false)) }
    var accessRevision by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(prefs, lifecycle) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == TRACKING_ENABLED || key == null) enabled = prefs.getBoolean(TRACKING_ENABLED,false)
            if (key == TRACKING_PAUSED || key == null) paused = prefs.getBoolean(TRACKING_PAUSED,false)
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) accessRevision++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            lifecycle.removeObserver(observer)
        }
    }
    val canNotify = remember(accessRevision) { context.trackingCanNotify() }
    val precise = remember(accessRevision) { context.hasPreciseLocation() }
    val gpsEnabled = remember(accessRevision) { context.isLocationEnabled() }
    val hasGms = remember(accessRevision) { context.hasGms() }
    val requestLocation=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        accessRevision++
        TrackingStarter.startVisible(context)
    }
    val notifications=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        accessRevision++
        if (allowed && prefs.trackingAllowed() && !context.hasPreciseLocation()) {
            requestLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
        } else if (allowed) TrackingStarter.startVisible(context)
    }
    fun requestAccess() {
        if (!hasGms || !prefs.trackingAllowed()) return
        when {
            !context.trackingCanNotify() -> {
                if (Build.VERSION.SDK_INT>=33 && androidx.core.content.ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
            }
            !context.hasPreciseLocation() -> requestLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
            !context.isLocationEnabled() -> context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            else -> TrackingStarter.startVisible(context)
        }
    }
    var erase by remember { mutableStateOf<String?>(null) }
    var currentDate by remember { mutableStateOf(LocalDate.now(TRIP_ZONE)) }
    var menu by remember { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    val today = selectedDate?.takeIf { it >= currentDate.minusDays(6).toString() && it <= currentDate.toString() } ?: currentDate.toString()
    LaunchedEffect(Unit) {
        while (true) { currentDate = LocalDate.now(TRIP_ZONE); kotlinx.coroutines.delay(15_000) }
    }
    val dao=remember { TripDatabase.open(context).trips() }
    var ready by remember { mutableStateOf(false) }
    var historyError by remember { mutableStateOf(false) }
    LaunchedEffect(currentDate) {
        try { TripStore.lock.withLock { TripStore.ready(context) }; ready=true }
        catch (error: kotlinx.coroutines.CancellationException) { throw error }
        catch (_: Exception) { historyError=true }
    }
    val days by remember { dao.days().catch { historyError=true; emit(emptyList()) } }.collectAsState(emptyList())
    val points = key(today, sim.enabled) {
        if (sim.enabled) emptyList() else remember(today) { dao.watchDay(today).catch { historyError=true; emit(emptyList()) } }.collectAsState(emptyList()).value
    }
    val dailyWork = key(today, sim.enabled) {
        if (sim.enabled) null else remember(today) { dao.watchWork(today).catch { historyError=true; emit(null) } }.collectAsState(null).value
    }
    val lines = remember(points) { tripLines(points) }
    val distance = remember(lines) { lines.sumOf { segment -> segment.zipWithNext().sumOf { (a,b) ->
        val meters = FloatArray(1); android.location.Location.distanceBetween(a.first,a.second,b.first,b.second,meters); meters[0].toDouble()
    } } }
    val locale = Locale.forLanguageTag("id-ID")
    val dateLabel = DateTimeFormatter.ofPattern("d MMM", locale)
    val dates = (0L..6L).map { currentDate.minusDays(it) }
    val dayName = LocalDate.parse(today).format(dateLabel)
    var mapReady by remember(sim.enabled, today) { mutableStateOf(false) }
    var mapError by remember(sim.enabled, today) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt, mapReady, sim.enabled) { if (!mapReady) { kotlinx.coroutines.delay(15_000); mapError = true } }
    Column(Modifier.fillMaxSize()) {
        Txt("Kinerja", 34, true, modifier = Modifier.fillMaxWidth().padding(start=15.dp, top=14.dp, bottom=10.dp))
        Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFFE5EFE6))) {
            key(today, attempt) { SahayaGoogleMap(0, { mapReady=true; mapError=false }, { mapError=true }, emptyList(), {}, Modifier.fillMaxSize(),
                location = location.takeIf { !sim.enabled && lines.isEmpty() },
                simulatedPosition = if (sim.enabled) sim.latitude to sim.longitude else null, lines = lines, routeMarker = points.lastOrNull()?.let { it.lat to it.lon }) }
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Box {
                    TripPill(if (today == currentDate.toString()) "Hari Ini · $dayName" else dayName, 15) { menu=true }
                    DropdownMenu(menu, { menu=false }) {
                        dates.forEach { day -> DropdownMenuItem(text={ Txt(day.format(dateLabel) + if (day.toString() in days && !sim.enabled) " · Ada catatan" else "", 13) },
                            onClick={ selectDate(day.toString().takeUnless { day == currentDate }); menu=false }) }
                    }
                }
                TripPill("Riwayat", 7) { history=true }
            }
            if (sim.enabled) DevKinerjaControls(Modifier.align(Alignment.CenterEnd).padding(end=12.dp))
            if (mapError) TextButton(onClick={ attempt++; mapError=false; mapReady=false }, modifier=Modifier.align(Alignment.Center).background(Color.White, CircleShape)) { Txt("Peta belum dimuat · Coba lagi", 12, true) }
            Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start=12.dp,end=12.dp,bottom=36.dp),
                shape=RoundedCornerShape(15.dp), color=Color.White, shadowElevation=5.dp) {
                Column(Modifier.padding(13.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Txt(if (sim.enabled) "Simulasi · Contoh" else "Pencatatan Otomatis", 13, true)
                            if (!sim.enabled) Txt(when {
                                !recordingSelected(enabled, paused) -> "Nonaktif"
                                !hasGms -> "Google Play services tidak tersedia"
                                !canNotify -> "Perlu izin notifikasi"
                                !precise -> "Perlu izin lokasi presisi"
                                !gpsEnabled -> "Aktifkan GPS perangkat"
                                tracking == TrackingStatus.Ready -> "Aktif"
                                tracking == TrackingStatus.Waiting -> "Menunggu GPS"
                                else -> "Menunggu GPS"
                            }, 11)
                        }
                        if (!sim.enabled) Switch(checked=recordingSelected(enabled, paused), onCheckedChange={ value ->
                            if (value) {
                                TrackingStarter.setEnabled(context, true)
                                requestAccess()
                            } else TrackingStarter.setEnabled(context, false)
                        }, modifier=Modifier.semantics { contentDescription="Pelacakan GPS" })
                    }
                    if (!sim.enabled) TextButton(onClick = { onSummary(LocalDate.parse(today)) }) { Txt("Lihat ringkasan", 14, true) }
                    val work = if (sim.enabled) sim.workMs else dailyWork
                    val minutes = (work ?: 0L)/60_000
                    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Txt(if (work == null) "—" else "${minutes/60} j ${minutes%60} m", 22, true)
                            Txt("Durasi pencatatan aktif", 12)
                        }
                        Column(Modifier.weight(1f)) {
                            Txt(if (lines.none { it.size > 1 }) "—" else "${NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits=1 }.format(distance/1000)} km", 22, true)
                            Txt("Jarak rute", 12)
                        }
                    }
                }
            }
        }
    }
    if (history) AlertDialog(onDismissRequest={history=false}, title={Txt("Riwayat perjalanan",19,true)},
        text={Column(Modifier.verticalScroll(rememberScrollState())) {
            Txt("7 hari kalender WIB · Tersimpan di perangkat",12)
            val recorded=dates.filter { it.toString() in days && !sim.enabled }
            if (recorded.isEmpty()) Txt("Belum ada perjalanan tercatat.",13)
            recorded.forEach { day -> TextButton(onClick={selectDate(day.toString().takeUnless { day==currentDate }); history=false}) { Txt(day.format(dateLabel) + if (day==currentDate) " · Hari ini" else "",13,true) } }
            if (recorded.isNotEmpty()) {
                if (today in days) TextButton(onClick={history=false; erase=today}) { Txt("Hapus rute $dayName",12,true) }
                TextButton(onClick={history=false; erase="all"}) { Txt("Hapus semua rute",12,true) }
            }
            val legacy = prefs.all.entries.filter { it.key.startsWith("movement_") && it.value is Long }.sortedByDescending { it.key }.take(7)
            if (legacy.isNotEmpty() && !sim.enabled) {
                Txt("Arsip durasi bergerak · Tanpa rute",13,true)
                legacy.forEach { Txt("${it.key.removePrefix("movement_")} · ${durationClock(it.value as Long)}",12) }
            }
        }},confirmButton={TextButton(onClick={history=false}){Txt("Tutup",13,true)}})

    erase?.let { selected -> AlertDialog(onDismissRequest={erase=null},title={Txt("Hapus rute lokal?",18,true)},text={Txt("Pencatatan dijeda jika aktif. ${if(selected=="all") "Semua rute" else "Rute $selected"} dihapus dan tidak bisa dipulihkan lewat SAHAYA.")},confirmButton={TextButton(onClick={scope.launch { try {
        if (prefs.getBoolean(TRACKING_ENABLED,false)) TrackingStarter.pause(context)
        TripStore.erase(context,selected.takeUnless { it=="all" }); erase=null
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (_: Exception) { info("Penghapusan belum berhasil. Coba lagi.") } }}){Txt("Hapus",13,true)}},dismissButton={TextButton(onClick={erase=null}){Txt("Batal")}}) }
}

@Composable private fun TripPill(label: String, icon: Int, action: () -> Unit) {
    Surface(onClick=action,shape=CircleShape,color=Color.White,shadowElevation=4.dp) {
        Row(Modifier.heightIn(min=48.dp).padding(horizontal=11.dp,vertical=6.dp), verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            if (icon==7) NavGlyph(icon, Color(0xFF153327))
            Txt(label,14,true)
            if (icon!=7) NavGlyph(icon, Color(0xFF153327))
        }
    }
}
