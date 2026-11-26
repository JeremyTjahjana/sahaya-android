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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

internal fun tripLines(points: List<TripPoint>): List<List<Pair<Double,Double>>> =
    points.groupBy { Triple(it.shift,it.day,it.segment) }.values.map { group -> group.map { it.lat to it.lon } }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable internal fun TripPerformance(prefs: SharedPreferences, info: (String)->Unit, location: android.location.Location? = null,
    selectedDate: String? = null, selectDate: (String?) -> Unit = {}, onSummary: (LocalDate) -> Unit = {}, projected: FatigueResult? = null, example: Boolean = false) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val tracking by DriveTracking.status.collectAsState()
    var enabled by remember { mutableStateOf(prefs.getBoolean(TRACKING_ENABLED, true)) }
    var paused by remember { mutableStateOf(prefs.getBoolean(TRACKING_PAUSED, false)) }
    var accessRevision by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(prefs, lifecycle) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == TRACKING_ENABLED || key == null) enabled = prefs.getBoolean(TRACKING_ENABLED, true)
            if (key == TRACKING_PAUSED || key == null) paused = prefs.getBoolean(TRACKING_PAUSED, false)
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
    LaunchedEffect(enabled, paused, precise, canNotify, gpsEnabled, hasGms) {
        if (recordingSelected(enabled, paused) && hasGms && canNotify && precise && gpsEnabled) {
            TrackingStarter.startVisible(context)
        }
    }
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
    val points by remember(today) { dao.watchDay(today).catch { historyError=true; emit(emptyList()) } }.collectAsState(emptyList())
    val dayStart = LocalDate.parse(today).atStartOfDay(TRIP_ZONE).toInstant().toEpochMilli()
    val dayEnd = LocalDate.parse(today).plusDays(1).atStartOfDay(TRIP_ZONE).toInstant().toEpochMilli()
    val intervals by remember(today) { dao.watchRideIntervals(dayStart, dayEnd).catch { historyError=true; emit(emptyList()) } }.collectAsState(emptyList())
    val rideMillis = recordedRideMillis(intervals, dayStart, dayEnd)
    val snapshots by produceState(emptyList<FatigueSnapshotRow>(), today) {
        value = try { dao.fatigueSnapshots(dayStart,dayEnd) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { historyError=true; emptyList() }
    }
    val score = projected?.takeIf { it.at.atZone(TRIP_ZONE).toLocalDate().toString()==today }?.parts?.score
        ?: DevFatigueState.historyForDate(LocalDate.parse(today))?.score
        ?: snapshots.lastOrNull()?.score
    val devDay = DevFatigueState.historyForDate(LocalDate.parse(today))
    val devTrackActive = DevFatigueState.enabled && DevFatigueState.syntheticTrackEnabled && today == currentDate.toString() && DevFatigueState.waypoints.size >= 2
    LaunchedEffect(devTrackActive, DevFatigueState.waypoints, DevFatigueState.routeRetryToken) {
        if (devTrackActive && !DevFatigueState.hasCurrentRoadRoute()) {
            val wps = DevFatigueState.waypoints
            val key = roadRouteCacheKey(wps)
            DevFatigueState.routingInProgress = true
            DevFatigueState.routeFailed = false
            val solved = resolveRoadRoute(wps)
            DevFatigueState.applySolvedRoute(key, solved)
        }
    }
    val lines = remember(points, devTrackActive, DevFatigueState.waypoints, DevFatigueState.routedPath, DevFatigueState.routedKey, DevFatigueState.routedRoadFollowed) {
        if (devTrackActive) DevFatigueState.syntheticLines() else tripLines(points)
    }
    val mapWaypoints = if (devTrackActive) DevFatigueState.syntheticWaypoints() else emptyList()
    val distance = remember(lines) { lines.sumOf { segment -> segment.zipWithNext().sumOf { (a,b) ->
        val meters = FloatArray(1); android.location.Location.distanceBetween(a.first,a.second,b.first,b.second,meters); meters[0].toDouble()
    } } }
    val displayRideMillis = when {
        devDay != null -> devDay.rideMinutes * 60_000L
        else -> rideMillis
    }
    val displayMeters = when {
        devTrackActive -> DevFatigueState.syntheticDistanceMeters().takeIf { it > 0.0 }
        devDay != null && devDay.distanceMeters > 0.0 -> devDay.distanceMeters
        else -> distance.takeIf { lines.any { it.size > 1 } }
    }
    val locale = Locale.forLanguageTag("id-ID")
    val dateLabel = DateTimeFormatter.ofPattern("d MMM", locale)
    val dates = (0L..6L).map { currentDate.minusDays(it) }
    val dayName = LocalDate.parse(today).format(dateLabel)
    var mapReady by remember(today) { mutableStateOf(false) }
    var mapError by remember(today) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt, mapReady) { if (!mapReady) { kotlinx.coroutines.delay(15_000); mapError = true } }
    Column(Modifier.fillMaxSize()) {
        Txt("Kinerja", 34, true, modifier = Modifier.fillMaxWidth().padding(start=15.dp, top=14.dp, bottom=10.dp))
        Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFFE5EFE6))) {
            key(today, attempt) { SahayaGoogleMap(0, { mapReady=true; mapError=false }, { mapError=true }, emptyList(), {}, Modifier.fillMaxSize(),
                location = location.takeIf { lines.isEmpty() },
                lines = lines,
                routeMarker = if (devTrackActive) {
                    DevFatigueState.routedPath.takeIf { DevFatigueState.hasCurrentRoadRoute() }?.lastOrNull()
                        ?: DevFatigueState.waypoints.lastOrNull()?.let { it.lat to it.lon }
                } else points.lastOrNull()?.let { it.lat to it.lon },
                waypoints = emptyList()) }
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TripPill(if (today == currentDate.toString()) "Hari Ini · $dayName" else dayName, 15) { history = true }
                if (devTrackActive && DevFatigueState.routingInProgress) {
                    Surface(shape = CircleShape, color = Color.White, shadowElevation = 4.dp) {
                        Txt("Menghitung rute jalan...", 11, true, OnboardingGreen, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                } else if (devTrackActive && DevFatigueState.routeFailed) {
                    Surface(onClick = { DevFatigueState.routeRetryToken++ }, shape = CircleShape, color = Color.White, shadowElevation = 4.dp) {
                        Txt("Rute jalan gagal · Coba lagi", 11, true, Color(0xFF9A2D22), modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
            if (mapError) TextButton(onClick={ attempt++; mapError=false; mapReady=false }, modifier=Modifier.align(Alignment.Center).background(Color.White, CircleShape)) { Txt("Peta belum dimuat · Coba lagi", 12, true) }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=12.dp).padding(bottom=38.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
                TripSummaryCard(LocalDate.parse(today), currentDate, score, example && today==currentDate.toString(), onSummary)
                val homeSide by DriveTracking.homeSide.collectAsState()
                val status = when {
                    !recordingSelected(enabled, paused) -> if (paused) "Pencatatan dijeda" else "Pencatatan nonaktif"
                    !hasGms -> "Google Play services tidak tersedia"
                    !canNotify -> "Perlu izin notifikasi"
                    !precise -> "Perlu izin lokasi presisi"
                    !gpsEnabled -> "Aktifkan GPS perangkat"
                    HomeLocationStore.read(context)?.gated == true && homeSide == HomeSide.Inside -> "Siap · Di rumah"
                    tracking == TrackingStatus.Ready -> "Pelacakan Aktif · GPS"
                    else -> "Menunggu GPS"
                }
                val trackingOn = recordingSelected(enabled, paused)
                TripMetricsCard(
                    status = status,
                    recorded = displayRideMillis != null,
                    rideMillis = displayRideMillis,
                    meters = displayMeters,
                    trackingEnabled = trackingOn,
                    onToggleTracking = { on ->
                        TrackingStarter.setEnabled(context, on)
                        TrackingStarter.sync(context)
                        enabled = on
                        paused = false
                        if (on) requestAccess()
                    },
                    access = { requestAccess() },
                )
            }
        }
    }
    if (history) ModalBottomSheet(
        onDismissRequest = { history = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Txt("Pilih Tanggal & Riwayat", 20, true)
            Txt("7 hari kalender WIB · Tersimpan di perangkat", 12, color = Color(0xFF4F6255))
            Spacer(Modifier.height(2.dp))
            dates.forEach { day ->
                val dayStr = day.toString()
                val isSelected = dayStr == today
                val hasRecorded = dayStr in days
                val devRec = DevFatigueState.historyForDate(day)
                val title = when (day) {
                    currentDate -> "Hari Ini · ${day.format(dateLabel)}"
                    currentDate.minusDays(1) -> "Kemarin · ${day.format(dateLabel)}"
                    else -> day.format(dateLabel)
                }
                val subtitle = when {
                    devRec != null -> "Simulasi · ${rideDuration(devRec.rideMinutes.toDouble())} · Skor ${devRec.score}/100"
                    hasRecorded -> "Ada catatan rute"
                    else -> "Belum ada catatan"
                }
                Surface(
                    onClick = {
                        selectDate(dayStr.takeUnless { day == currentDate })
                        history = false
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) OnboardingMint else Color(0xFFF7FAF8),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isSelected) OnboardingGreen else Color(0xFFE0E8E2),
                    ),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Txt(title, 14, true, if (isSelected) OnboardingGreen else Color(0xFF1A2E22))
                            Txt(subtitle, 12, color = Color(0xFF4F6255))
                        }
                        if (isSelected) {
                            Surface(color = OnboardingGreen, shape = CircleShape) {
                                Txt("Dipilih", 11, true, Color.White, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                    }
                }
            }
            val recorded = dates.filter { it.toString() in days }
            if (recorded.isNotEmpty()) {
                HorizontalDivider(color = Color(0xFFE4EAE6), modifier = Modifier.padding(vertical = 4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (today in days) {
                        OutlinedButton(
                            onClick = { history = false; erase = today },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) { Txt("Hapus $dayName", 12, true, Color(0xFF9A2D22)) }
                    }
                    OutlinedButton(
                        onClick = { history = false; erase = "all" },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) { Txt("Hapus semua rute", 12, true, Color(0xFF9A2D22)) }
                }
            }
            val legacy = prefs.all.entries.filter { it.key.startsWith("movement_") && it.value is Long }.sortedByDescending { it.key }.take(7)
            if (legacy.isNotEmpty()) {
                Txt("Arsip durasi bergerak · Tanpa rute", 13, true)
                legacy.forEach { Txt("${it.key.removePrefix("movement_")} · ${durationClock(it.value as Long)}", 12, color = Color(0xFF4F6255)) }
            }
        }
    }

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

@Composable internal fun TripSummaryCard(date: LocalDate, today: LocalDate, score: Int?, example: Boolean, onSummary: (LocalDate) -> Unit) {
    Surface(onClick = { onSummary(date) }, modifier = Modifier.fillMaxWidth().testTag("trip-summary"),
        shape = RoundedCornerShape(16.dp), color = Color.White, border = androidx.compose.foundation.BorderStroke(1.2.dp, Color(0xFFE88A25)), shadowElevation = 3.dp) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(Color(0xFFFFEFE0), CircleShape), contentAlignment = Alignment.Center) {
                NavGlyph(18, Color(0xFFE58320))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Txt(if (date == today) "Lihat Ringkasan Hari Ini" else "Lihat Ringkasan · ${date.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID")))}", 16, true)
                Txt(score?.let { "Lelah $it/100" } ?: "Data belum lengkap", 14, color = Color(0xFF4F6255))
            }
            NavGlyph(14, Color(0xFF617166))
        }
    }
}

@Composable internal fun TripMetricsCard(
    status: String,
    recorded: Boolean,
    rideMillis: Long?,
    meters: Double?,
    trackingEnabled: Boolean = true,
    onToggleTracking: ((Boolean) -> Unit)? = null,
    access: () -> Unit,
) {
    val activeDot = status.startsWith("Pelacakan Aktif") || status.startsWith("Siap") || status.startsWith("GPS aktif")
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, shadowElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(9.dp).background(if (activeDot) Color(0xFF22B55E) else Color(0xFF9EA6A1), CircleShape))
                Txt(status, 13, true, modifier = Modifier.weight(1f))
                if (onToggleTracking != null) {
                    Txt(if (trackingEnabled) "Lacak" else "Mati", 12, true, if (trackingEnabled) OnboardingGreen else Color(0xFF617166))
                    Switch(
                        checked = trackingEnabled,
                        onCheckedChange = onToggleTracking,
                        modifier = Modifier.testTag("kinerja-tracking-switch").semantics { contentDescription = "Lacak perjalanan" },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Txt(if (recorded && rideMillis != null) rideDuration(rideMillis / 60_000.0) else "—", 24, true)
                    Txt("Durasi berkendara", 12, color = Color(0xFF4F6255))
                }
                Column(Modifier.weight(1f)) {
                    Txt(meters?.let { "${NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply { maximumFractionDigits=1 }.format(it/1000)} km" } ?: "—", 24, true)
                    Txt("Jarak rute", 12, color = Color(0xFF4F6255))
                }
            }
            if (!recorded) Txt("Belum ada catatan berkendara", 12, color = Color(0xFF4F6255))
            if (status.startsWith("Perlu") || status.startsWith("Aktifkan")) TextButton(onClick=access) { Txt("Atur izin pelacakan", 13, true, OnboardingGreen) }
        }
    }
}
