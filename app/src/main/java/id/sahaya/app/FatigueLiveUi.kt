package id.sahaya.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.time.Instant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.health.connect.client.PermissionController

internal data class FatigueLiveView(val result: FatigueResult, val recordedMinutes: Double? = null,
    val breaks: List<FatigueBreak> = emptyList(), val candidate: FatigueBreakRow? = null, val epoch: Long = 0,
    val snapshots: List<FatigueSnapshotRow> = emptyList())
@Composable internal fun rememberFatigueLive(refresh: Int, enabled: Boolean): FatigueLiveView {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resume by remember { mutableIntStateOf(0) }
    var foreground by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) { resume++; foreground = true }
            if (event == Lifecycle.Event.ON_PAUSE) foreground = false
        }
        val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == TRACKING_ENABLED || key == FATIGUE_SLEEP_OPT_IN || key == FATIGUE_SLEEP_SOURCE ||
                key == "manual_sleep_day" || key == "manual_sleep_start" || key == "manual_sleep_end" || key == null) resume++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        lifecycle.addObserver(observer)
        foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        onDispose { lifecycle.removeObserver(observer); prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val empty = remember(resume, refresh) { FatigueLiveView(fatigueScore(FatigueInput(Instant.now()))) }
    val view by produceState(empty, refresh, resume, enabled, foreground) {
        if (!enabled || !foreground) return@produceState
        val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        val trackingOn = prefs.getBoolean(TRACKING_ENABLED, true) && context.hasPreciseLocation()
        val epoch = TripStore.epoch.get()
        try {
            val at = Instant.now()
            val captured = if (trackingOn) TripStore.lock.withLock {
                if (epoch != TripStore.epoch.get()) return@withLock null
                val dao = TripDatabase.open(context).trips()
                val from = at.minusSeconds(86400).toEpochMilli()
                dao.fatigueIntervals(from, at.toEpochMilli()) to dao.fatigueBreaks(from, at.toEpochMilli())
            } else emptyList<FatigueCaptureInterval>() to emptyList()
            val intervals = captured?.first.orEmpty()
            val breakRows = captured?.second.orEmpty()
            val activity = if (trackingOn) {
                val raw = fatigueRecordedActivity(intervals, at)
                if (raw.rides == null && intervals.isEmpty()) FatigueRecordedActivity(emptyList(), 0.0, false) else raw
            } else FatigueRecordedActivity(null, 0.0, false)
            val breaks = breakRows.mapNotNull { row ->
                if (row.startWall >= row.endWall || row.confirmedWall < row.endWall) null
                else FatigueBreak(row.id, FatigueSpan(Instant.ofEpochMilli(row.startWall), Instant.ofEpochMilli(row.endWall)), Instant.ofEpochMilli(row.confirmedWall))
            }
            val optIn = prefs.getBoolean(FATIGUE_SLEEP_OPT_IN, false)
            val source = prefs.getString(FATIGUE_SLEEP_SOURCE, null)
            val canReadHc = withTimeoutOrNull(3000) { fatigueCanReadSleep(context) } == true
            val records = if (optIn || canReadHc) withTimeoutOrNull(5000) { fatigueSleepRecords(context, at) } else null
            val hcSleep = if (canReadHc && records != null) fatigueSleepForSource(records, source, at) else FatigueSleep()
            val sleep = if (hcSleep.asleep != null && hcSleep.wokeAt != null) hcSleep
            else ManualSleepStore.readFor(context, at)?.copy(priorSleepMinutesByDay = hcSleep.priorSleepMinutesByDay) ?: hcSleep
            val window = FatigueSpan(at.minusSeconds(86_400), at)
            val inPilot = intervals.none { it.moving && !it.inPilot }
            val bmkgWeather = if (!activity.rides.isNullOrEmpty() && inPilot) withContext(Dispatchers.IO) {
                fatigueWeatherCoverage(FatigueWeatherArchive.read(context), window, true)
            } else emptyList()
            val rideMinutesTotal = activity.rides?.sumOf { it.minutes } ?: 0.0
            val bmkgCovered = if (bmkgWeather.isNotEmpty() && !activity.rides.isNullOrEmpty()) {
                activity.rides.sumOf { r -> bmkgWeather.sumOf { w -> r.intersect(w.span)?.minutes ?: 0.0 } }
            } else 0.0
            val weather = if (rideMinutesTotal > 0.0 && bmkgCovered < rideMinutesTotal - 0.5) {
                withTimeoutOrNull(6_000) { loadBogorHourlyHeatHistory() }?.takeIf { it.isNotEmpty() } ?: bmkgWeather
            } else bmkgWeather
            val result = fatigueScore(FatigueInput(at, sleep.asleep, sleep.wokeAt, activity.rides, breaks, weather, sleep.priorSleepMinutesByDay))
            if (epoch == TripStore.epoch.get()) {
                val candidate = if (trackingOn) fatigueBreakCandidate(intervals, at)?.takeIf { c ->
                    breaks.none { it.span.intersect(FatigueSpan(Instant.ofEpochMilli(c.startWall), Instant.ofEpochMilli(c.endWall))) != null }
                } else null
                val snapshots = TripStore.lock.withLock {
                    if (epoch != TripStore.epoch.get()) return@withLock null
                    val dao = TripDatabase.open(context).trips()
                    result.parts.score?.let { score ->
                        val end = at.toEpochMilli()
                        if (dao.fatigueSnapshots(end - 60_000, end).lastOrNull()?.score != score)
                            dao.putFatigueSnapshot(FatigueSnapshotRow(end, FATIGUE_VERSION, score, if (refresh > 0) "diperbarui" else "dicatat"))
                    }
                    val from = at.atZone(FATIGUE_WIB).toLocalDate().minusDays(6).atStartOfDay(FATIGUE_WIB).toInstant()
                    dao.fatigueSnapshots(from.toEpochMilli(), at.toEpochMilli() + 1).filter { it.version == FATIGUE_VERSION }
                } ?: emptyList()
                value = FatigueLiveView(result, activity.recordedMinutes.takeIf { intervals.isNotEmpty() }, breaks, candidate, epoch, snapshots)
            }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { value = empty }
    }
    return if (!enabled || !foreground) empty else view
}
@Composable internal fun FatigueConfirmBreak(view: FatigueLiveView, refreshed: () -> Unit) {
    val candidate = view.candidate ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(candidate) { mutableStateOf(false) }
    var error by remember(candidate) { mutableStateOf(false) }
    Text("Jeda teramati · ${(candidate.endWall - candidate.startWall) / 60_000} menit. Apakah ini rehat?")
    TextButton(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            try { error = !confirmFatigueBreak(context, candidate, view.epoch); if (!error) refreshed() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }) { Text("Konfirmasi rehat") }
    if (error) Text("Jeda belum dapat dikonfirmasi. Buka panel lagi untuk memperbarui data.")
}

@Composable internal fun FatigueSleepSettings() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("work", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var opted by remember { mutableStateOf(prefs.getBoolean(FATIGUE_SLEEP_OPT_IN, false)) }
    var granted by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf(prefs.getString(FATIGUE_SLEEP_SOURCE, null)) }
    var sources by remember { mutableStateOf(emptyList<String>()) }
    var reload by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) reload++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val request = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { permissions ->
        opted = fatigueSleepPermission in permissions
        prefs.edit().putBoolean(FATIGUE_SLEEP_OPT_IN, opted).apply()
        reload++
    }
    suspend fun clearSnapshots() = TripStore.lock.withLock {
        if (context.getDatabasePath("sahaya-trips.db").exists())
            TripDatabase.open(context).trips().eraseFatigueSnapshots(Long.MIN_VALUE, Long.MAX_VALUE)
    }
    LaunchedEffect(reload, opted) {
        granted = opted && withTimeoutOrNull(3000) { fatigueCanReadSleep(context) } == true
        sources = if (granted) withTimeoutOrNull(5000) { fatigueSleepRecords(context, Instant.now()) }
            .orEmpty().map { it.metadata.dataOrigin.packageName }.distinct().sorted() else emptyList()
        if (opted && !granted) runCatching { clearSnapshots() }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).background(OnboardingMint, androidx.compose.foundation.shape.CircleShape),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            NavGlyph(19, OnboardingGreen)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Txt("Health Connect (Data Tidur)", 13, true)
            Txt(
                when {
                    granted -> "Terhubung"
                    fatigueHealthClient(context) == null -> "Belum tersedia di perangkat ini"
                    else -> "Belum terhubung"
                },
                11,
                color = androidx.compose.ui.graphics.Color(0xFF4F6255),
            )
        }
        if (opted || granted) {
            TextButton(onClick = {
                prefs.edit().putBoolean(FATIGUE_SLEEP_OPT_IN, false).putBoolean("fatigue_example_retired", true).remove(FATIGUE_SLEEP_SOURCE).apply()
                opted = false; source = null
                scope.launch { clearSnapshots() }
            }) { Txt("Putuskan", 12, true, OnboardingGreen) }
        } else if (fatigueHealthClient(context) != null) {
            TextButton(onClick = {
                scope.launch {
                    if (fatigueCanReadSleep(context)) { prefs.edit().putBoolean(FATIGUE_SLEEP_OPT_IN, true).apply(); opted = true }
                    else request.launch(setOf(fatigueSleepPermission))
                }
            }) { Txt("Hubungkan", 12, true, OnboardingGreen) }
        }
    }
    if (granted && (sources.size > 1 || (source != null && source !in sources))) {
        Column(Modifier.padding(start = 58.dp, end = 12.dp, bottom = 6.dp)) {
            sources.forEach { pkg ->
                val label = remember(pkg) { runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg) }
                TextButton(onClick = { scope.launch {
                    TripStore.lock.withLock {
                        TripDatabase.open(context).trips().eraseFatigueSnapshots(Long.MIN_VALUE, Long.MAX_VALUE)
                        prefs.edit().putString(FATIGUE_SLEEP_SOURCE, pkg).apply()
                    }
                    source = pkg
                } }, enabled = source != pkg) { Txt(label, 12) }
            }
        }
    }
}
