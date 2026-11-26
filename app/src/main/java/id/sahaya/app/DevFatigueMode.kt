package id.sahaya.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class DevField { SLEEP, WAKE, RIDE, HOT, REST }

internal data class DevWaypoint(
    val name: String,
    val lat: Double,
    val lon: Double,
)

internal val DEFAULT_BOGOR_WAYPOINTS = listOf(
    DevWaypoint("Stasiun Bogor", -6.595038, 106.790555),
    DevWaypoint("Kebun Raya Bogor", -6.597629, 106.799568),
    DevWaypoint("Botani Square", -6.601297, 106.807168),
    DevWaypoint("Tugu Kujang", -6.601540, 106.805115),
    DevWaypoint("Alun-Alun Kota Bogor", -6.595600, 106.791800),
)

internal data class DevDayHistory(
    val date: LocalDate,
    val sleepHours: Double,
    val rideMinutes: Int,
    val distanceMeters: Double,
    val score: Int,
)

internal data class DevFatigueDraft(
    val sleepText: String = "00.30",
    val wakeText: String = "05.45",
    val rideHours: String = "4",
    val rideMinutes: String = "20",
    val hotHours: String = "1",
    val hotMinutes: String = "45",
    val restMinutes: String = "30",
    val nightPeak: Boolean = false,
    val priorSleepHours: List<String> = List(6) { "7.0" },
)

internal data class DevFatigueCalculation(
    val result: FatigueResult?,
    val restMinutes: Int,
    val rideTotalMinutes: Int,
    val errors: Map<DevField, String>,
)

internal fun devPriorSleepMinutes(rawHours: List<String>): List<Double> =
    rawHours.mapNotNull { raw ->
        raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..16.0 }?.times(60.0)
    }

internal fun devTrackDistanceMeters(waypoints: List<DevWaypoint>): Double {
    if (waypoints.size < 2) return 0.0
    val result = FloatArray(1)
    return waypoints.zipWithNext().sumOf { (a, b) ->
        Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, result)
        result[0].toDouble()
    }
}

internal fun devFatigueCalculate(day: LocalDate, draft: DevFatigueDraft): DevFatigueCalculation {
    val errors = mutableMapOf<DevField, String>()
    fun parseClock(raw: String): LocalTime? {
        val cleaned = raw.trim().replace('.', ':')
        val parts = cleaned.split(':')
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val m = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        return LocalTime.of(h, m)
    }
    val sleepTime = parseClock(draft.sleepText)
    val wakeTime = parseClock(draft.wakeText)
    if (sleepTime == null) errors[DevField.SLEEP] = "Isi jam mulai tidur (JJ.MM)."
    if (wakeTime == null) errors[DevField.WAKE] = "Isi jam bangun (JJ.MM)."
    fun parseDuration(hRaw: String, mRaw: String, field: DevField): Int? {
        val h = hRaw.trim().ifEmpty { "0" }.toIntOrNull()?.takeIf { it in 0..24 }
        val m = mRaw.trim().ifEmpty { "0" }.toIntOrNull()?.takeIf { it in 0..59 }
        val total = if (h != null && m != null) (h * 60 + m).takeIf { it <= 1440 } else null
        if (total == null) errors[field] = "Isi 0–24 jam dan 0–59 menit."
        return total
    }
    val ride = parseDuration(draft.rideHours, draft.rideMinutes, DevField.RIDE)
    val hot = parseDuration(draft.hotHours, draft.hotMinutes, DevField.HOT)
    val rest = draft.restMinutes.trim().ifEmpty { "0" }.toIntOrNull()?.takeIf { it in 0..1440 }
    if (rest == null || (ride != null && rest + ride > 1440)) {
        errors[DevField.REST] = "Berkendara dan istirahat maksimal 24 jam."
    }
    if (hot != null && ride != null && hot > ride) {
        errors[DevField.HOT] = "Durasi panas tidak boleh melebihi berkendara."
    }
    if (sleepTime != null && sleepTime == wakeTime) {
        errors[DevField.WAKE] = "Jam bangun harus berbeda dari mulai tidur."
    }
    if (errors.isNotEmpty()) return DevFatigueCalculation(null, rest ?: 0, ride ?: 0, errors)
    val at = day.atTime(18, 0).atZone(FATIGUE_WIB).toInstant()
    val wake = day.atTime(wakeTime!!).atZone(FATIGUE_WIB).toInstant().let { if (it > at) it.minusSeconds(86400) else it }
    val sleep = wake.atZone(FATIGUE_WIB).toLocalDate().atTime(sleepTime!!).atZone(FATIGUE_WIB).toInstant()
        .let { if (it >= wake) it.minusSeconds(86400) else it }
    val sleepMinutes = FatigueSpan(sleep, wake).intersect(FatigueSpan(at.minusSeconds(86400), at))?.minutes ?: 0.0
    val clockPoints = if (draft.nightPeak) 15.0 else 0.0
    val debtHours = fatigueCumulativeSleepDebtHours(devPriorSleepMinutes(draft.priorSleepHours))
    val result = fatigueResultFromFeatures(
        at = at,
        sleepMinutes = sleepMinutes,
        awakeMinutes = Duration.between(wake, at).toMillis() / 60_000.0,
        clockPoints = clockPoints,
        rideMinutes = ride!!.toDouble(),
        recentLoadMinutes = fatigueRestCredit(fatigueAddRideLoad(0.0, ride.toDouble()), rest!!.toDouble()),
        degreeHours = hot!! / 60.0 * fatigueExcessHeat(32.0, 65.0),
        hotMinutes = hot.toDouble(),
        sleepDebtHours = debtHours,
    )
    return DevFatigueCalculation(result, rest, ride, emptyMap())
}

internal object DevFatigueState {
    var enabled by mutableStateOf(false)
    var day by mutableStateOf(LocalDate.now(FATIGUE_WIB))
        private set
    var draft by mutableStateOf(DevFatigueDraft())
    var applied by mutableStateOf<FatigueResult?>(null)
        private set
    var appliedRestMinutes by mutableIntStateOf(30)
        private set
    var appliedRideMinutes by mutableIntStateOf(260)
        private set
    var syntheticTrackEnabled by mutableStateOf(true)
    var waypoints by mutableStateOf(DEFAULT_BOGOR_WAYPOINTS)
    var routedPath by mutableStateOf<List<Pair<Double, Double>>>(emptyList())
    var routedDistanceMeters by mutableStateOf<Double?>(null)
    var routedKey by mutableStateOf("")
    var routedRoadFollowed by mutableStateOf(false)
    var routingInProgress by mutableStateOf(false)
    var routeFailed by mutableStateOf(false)
    var routeRetryToken by mutableIntStateOf(0)
    var testHighFatigueEmailSignal by mutableIntStateOf(0)

    fun hasCurrentRoadRoute(): Boolean =
        routedRoadFollowed && routedPath.size >= 2 && routedKey == roadRouteCacheKey(waypoints)

    fun applySolvedRoute(key: String, solved: RoadRouteResult) {
        if (key != roadRouteCacheKey(waypoints)) return
        routingInProgress = false
        if (solved.roadFollowed && solved.points.size >= 2) {
            routedKey = key
            routedPath = solved.points
            routedDistanceMeters = solved.distanceMeters
            routedRoadFollowed = true
            routeFailed = false
        } else {
            routedKey = ""
            routedPath = emptyList()
            routedDistanceMeters = null
            routedRoadFollowed = false
            routeFailed = true
        }
    }

    fun open(today: LocalDate) {
        day = today
        if (applied == null) {
            val calc = devFatigueCalculate(today, draft)
            applied = calc.result
            appliedRestMinutes = calc.restMinutes
            appliedRideMinutes = calc.rideTotalMinutes
        }
    }

    fun apply(today: LocalDate): Boolean {
        day = today
        val calc = devFatigueCalculate(today, draft)
        val result = calc.result ?: return false
        applied = result
        appliedRestMinutes = calc.restMinutes
        appliedRideMinutes = calc.rideTotalMinutes
        enabled = true
        return true
    }

    fun reset() {
        draft = DevFatigueDraft()
        waypoints = DEFAULT_BOGOR_WAYPOINTS
        syntheticTrackEnabled = true
    }

    fun projectedFor(today: LocalDate): FatigueResult? =
        if (enabled && day == today) applied else null

    fun breaksFor(today: LocalDate): List<FatigueBreak> {
        val current = projectedFor(today) ?: return emptyList()
        if (appliedRestMinutes <= 0) return emptyList()
        val end = current.at.minusSeconds(1800)
        val start = end.minusSeconds(appliedRestMinutes * 60L)
        return listOf(FatigueBreak("dev-rest", FatigueSpan(start, end), end))
    }

    fun syntheticLines(): List<List<Pair<Double, Double>>> =
        if (enabled && syntheticTrackEnabled && waypoints.size >= 2 && hasCurrentRoadRoute()) {
            listOf(routedPath)
        } else emptyList()

    fun syntheticDistanceMeters(): Double =
        if (hasCurrentRoadRoute()) (routedDistanceMeters ?: 0.0) else 0.0

    fun syntheticWaypoints(): List<DevWaypoint> =
        if (enabled && syntheticTrackEnabled) waypoints else emptyList()

    fun timelineFor(targetDate: LocalDate): List<FatigueResult> {
        if (!enabled || targetDate != day) return emptyList()
        val endResult = applied ?: return emptyList()
        val sleepMin = endResult.sleepMinutes ?: 360.0
        val rideTotal = (endResult.rideMinutes ?: 240.0).coerceAtLeast(0.0)
        val hotTotal = (endResult.hotMinutes ?: 0.0).coerceAtLeast(0.0)
        val restMin = appliedRestMinutes.toDouble().coerceAtLeast(0.0)
        val debtH = endResult.sleepDebtHours
        val wakeHours = ((endResult.awakeMinutes ?: 720.0) / 60.0).coerceAtLeast(11.0)
        fun snap(hour: Int, minute: Int, rideFrac: Double, hotFrac: Double, applyRest: Boolean, hoursBeforeEnd: Double, clockPts: Double): FatigueResult {
            val t = targetDate.atTime(hour, minute).atZone(FATIGUE_WIB).toInstant()
            val r = rideTotal * rideFrac
            val h = hotTotal * hotFrac
            val load = if (applyRest && restMin > 0.0) fatigueRestCredit(fatigueAddRideLoad(0.0, r), restMin) else fatigueAddRideLoad(0.0, r)
            return fatigueResultFromFeatures(
                at = t,
                sleepMinutes = sleepMin,
                awakeMinutes = (wakeHours - hoursBeforeEnd).coerceAtLeast(0.5) * 60.0,
                clockPoints = clockPts,
                rideMinutes = r,
                recentLoadMinutes = load,
                degreeHours = h / 60.0 * fatigueExcessHeat(32.0, 65.0),
                hotMinutes = h,
                sleepDebtHours = debtH,
            )
        }
        return listOf(
            snap(7, 0, 0.0, 0.0, false, 11.0, 0.0),
            snap(11, 30, 0.45, 0.25, false, 6.5, 0.0),
            snap(14, 30, 0.72, 0.75, true, 3.5, 5.0),
            endResult,
        )
    }

    fun historyForDate(targetDate: LocalDate): DevDayHistory? {
        if (!enabled) return null
        val diff = java.time.temporal.ChronoUnit.DAYS.between(targetDate, day).toInt()
        if (diff == 0) {
            val current = applied ?: return null
            return DevDayHistory(
                date = targetDate,
                sleepHours = (current.sleepMinutes ?: 0.0) / 60.0,
                rideMinutes = appliedRideMinutes,
                distanceMeters = if (syntheticTrackEnabled) syntheticDistanceMeters() else 0.0,
                score = current.parts.score ?: 0,
            )
        }
        if (diff !in 1..6) return null
        val sleepH = draft.priorSleepHours.getOrNull(diff - 1)?.trim()?.replace(',', '.')?.toDoubleOrNull() ?: 7.0
        val sampleRideMin = (180 + (diff * 25) % 150)
        val sampleDist = sampleRideMin * 260.0
        val dayRes = fatigueResultFromFeatures(
            at = targetDate.atTime(18, 0).atZone(FATIGUE_WIB).toInstant(),
            sleepMinutes = sleepH * 60.0,
            awakeMinutes = 12.5 * 60.0,
            clockPoints = 0.0,
            rideMinutes = sampleRideMin.toDouble(),
            recentLoadMinutes = 90.0,
            degreeHours = 4.0,
            hotMinutes = 60.0,
        )
        return DevDayHistory(targetDate, sleepH, sampleRideMin, sampleDist, dayRes.parts.score ?: 0)
    }
}

@Composable
internal fun DevFatigueScreen(close: () -> Unit) {
    BackHandler { close() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now(FATIGUE_WIB) }
    val lookup = remember(context) { AndroidHomeAddressLookup(context) }
    LaunchedEffect(today) { DevFatigueState.open(today) }
    LaunchedEffect(DevFatigueState.waypoints, DevFatigueState.routeRetryToken) {
        val wps = DevFatigueState.waypoints
        val key = roadRouteCacheKey(wps)
        if (DevFatigueState.hasCurrentRoadRoute()) return@LaunchedEffect
        DevFatigueState.routingInProgress = true
        DevFatigueState.routeFailed = false
        val solved = resolveRoadRoute(wps)
        DevFatigueState.applySolvedRoute(key, solved)
    }
    val draft = DevFatigueState.draft
    val calculation = remember(today, draft) { devFatigueCalculate(today, draft) }
    var notifFeedback by remember { mutableStateOf<String?>(null) }
    var pendingNotif by remember { mutableStateOf<Triple<Int, String, String>?>(null) }
    var editingWaypointIndex by remember { mutableStateOf<Int?>(null) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val pending = pendingNotif
        pendingNotif = null
        if (granted && pending != null) {
            notifFeedback = if (postDevTestNotification(context, pending.first, pending.second, pending.third))
                "Notifikasi \"${pending.second}\" dikirim." else "Izin notifikasi belum aktif di pengaturan Android."
        } else if (!granted) {
            notifFeedback = "Izin notifikasi ditolak. Aktifkan di Pengaturan Android."
        }
    }
    fun sendTestNotification(id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotif = Triple(id, title, body)
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        notifFeedback = if (postDevTestNotification(context, id, title, body))
            "Notifikasi \"$title\" dikirim." else "Aktifkan notifikasi SAHAYA di Pengaturan Android."
    }

    val locale = Locale.forLanguageTag("id-ID")
    val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", locale)
    val kmFmt = remember { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            TextButton(onClick = close, modifier = Modifier.align(Alignment.CenterStart), contentPadding = PaddingValues(end = 12.dp)) {
                Txt("‹  Kembali", 15, true)
            }
            Txt("Mode Dev", 22, true, modifier = Modifier.align(Alignment.Center))
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
                NavGlyph(23, Color(0xFF1A2E22))
            }
        }
        Surface(color = Color(0xFFDC7A19), shape = CircleShape) {
            Txt("DEVELOPER MODE ACTIVE", 12, true, Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        Txt("Simulasi Skor Lelah, utang tidur 7 hari, rute sintetis A–E, dan uji notifikasi.", 12, color = Color(0xFF4F6255))

        DevCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Hasil Simulasi Skor Lelah (Real-time)", 15, true, modifier = Modifier.weight(1f))
                Txt("Bypass Sensor Aktif", 11, color = Color(0xFF4F6255))
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Txt("${calculation.result?.parts?.score ?: "—"} / 100", 36, true, modifier = Modifier.testTag("dev-fatigue-output"))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NavGlyph(18, Color(0xFF1A2E22))
                    FatigueSegments(calculation.result?.parts?.score, Modifier.weight(1f))
                }
                calculation.result?.let { r ->
                    val p = r.parts
                    val sleepAwake = ((p.sleep ?: 0.0) + (p.awake ?: 0.0)).toInt()
                    val debtPts = p.sleepDebt.toInt()
                    val rideHeat = ((p.rideLong ?: 0.0) + (p.rideShort ?: 0.0) + (p.heat ?: 0.0)).toInt()
                    val clock = p.clock.toInt()
                    Txt("Tidur+Terjaga: +$sleepAwake | Utang 7h: +$debtPts | Berkendara: +$rideHeat | Rawan: +$clock", 11, color = Color(0xFF4F6255))
                }
            }
        }

        DevCard("Parameter Tidur & Terjaga (Hari Ini)") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    TimePickerField(
                        label = "Jam Mulai Tidur",
                        value = draft.sleepText,
                        onSelect = { DevFatigueState.draft = draft.copy(sleepText = it) },
                        modifier = Modifier.fillMaxWidth(),
                        separator = '.',
                        tag = "dev-sleep",
                        isError = DevField.SLEEP in calculation.errors,
                    )
                    calculation.errors[DevField.SLEEP]?.let { Txt(it, 11, color = Color(0xFF9A2D22)) }
                }
                Column(Modifier.weight(1f)) {
                    TimePickerField(
                        label = "Jam Bangun",
                        value = draft.wakeText,
                        onSelect = { DevFatigueState.draft = draft.copy(wakeText = it) },
                        modifier = Modifier.fillMaxWidth(),
                        separator = '.',
                        tag = "dev-wake",
                        isError = DevField.WAKE in calculation.errors,
                    )
                    calculation.errors[DevField.WAKE]?.let { Txt(it, 11, color = Color(0xFF9A2D22)) }
                }
            }
        }

        DevCard("Riwayat Tidur 1 Minggu (Utang Tidur Kumulatif)") {
            val debtH = calculation.result?.sleepDebtHours ?: 0.0
            val debtP = calculation.result?.parts?.sleepDebt ?: 0.0
            Txt("Total utang tidur 6 hari lalu: ${String.format(locale, "%.1f", debtH)} jam (+${String.format(locale, "%.1f", debtP)} poin)", 12, true, OnboardingGreen)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { DevFatigueState.draft = draft.copy(priorSleepHours = List(6) { "5.0" }) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                ) { Txt("Kurang Tidur (5j)", 11, true, Color(0xFFC94A29)) }
                OutlinedButton(
                    onClick = { DevFatigueState.draft = draft.copy(priorSleepHours = List(6) { "7.5" }) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                ) { Txt("Tidur Normal (7,5j)", 11, true, OnboardingGreen) }
            }
            draft.priorSleepHours.forEachIndexed { idx, value ->
                val dateLabel = today.minusDays((idx + 1).toLong()).format(dayFmt)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Txt("H-${idx + 1} · $dateLabel", 13, modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        value = value,
                        onValueChange = { raw ->
                            val filtered = raw.filter { it.isDigit() || it == '.' || it == ',' }.take(4)
                            val updated = draft.priorSleepHours.toMutableList().also { it[idx] = filtered }
                            DevFatigueState.draft = draft.copy(priorSleepHours = updated)
                        },
                        modifier = Modifier.width(78.dp).testTag("dev-sleep-h${idx + 1}"),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                    )
                    Txt("jam", 12, color = Color(0xFF4F6255))
                }
            }
        }

        DevCard("Parameter Aktivitas") {
            DevDurationRow(
                "Total Berkendara (24 Jam)", draft.rideHours, draft.rideMinutes, "dev-ride",
                calculation.errors[DevField.RIDE],
                onHours = { DevFatigueState.draft = draft.copy(rideHours = it.filter(Char::isDigit).take(2)) },
                onMinutes = { DevFatigueState.draft = draft.copy(rideMinutes = it.filter(Char::isDigit).take(2)) },
            )
            DevDurationRow(
                "Di Cuaca Panas", draft.hotHours, draft.hotMinutes, "dev-hot",
                calculation.errors[DevField.HOT],
                onHours = { DevFatigueState.draft = draft.copy(hotHours = it.filter(Char::isDigit).take(2)) },
                onMinutes = { DevFatigueState.draft = draft.copy(hotMinutes = it.filter(Char::isDigit).take(2)) },
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Total Istirahat", 14, modifier = Modifier.weight(1f))
                OutlinedTextField(
                    draft.restMinutes,
                    { DevFatigueState.draft = draft.copy(restMinutes = it.filter(Char::isDigit).take(4)) },
                    Modifier.width(96.dp).testTag("dev-rest"),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    isError = DevField.REST in calculation.errors,
                )
                Txt("menit", 13)
            }
            calculation.errors[DevField.REST]?.let { Txt(it, 11, color = Color(0xFF9A2D22)) }
        }

        DevCard("Rute Sintetis (A → B → C → D → E)") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Txt("Tampilkan Rute Sintetis di Kinerja", 14, true)
                    val totalKm = DevFatigueState.syntheticDistanceMeters() / 1000.0
                    val routeSubtitle = when {
                        DevFatigueState.routingInProgress -> "${DevFatigueState.waypoints.size} titik · Menghitung rute jalan..."
                        DevFatigueState.routeFailed -> "${DevFatigueState.waypoints.size} titik · Gagal memuat rute jalan (cek internet)"
                        DevFatigueState.hasCurrentRoadRoute() -> "${DevFatigueState.waypoints.size} titik · Mengikuti jalan · ${kmFmt.format(totalKm)} km"
                        else -> "${DevFatigueState.waypoints.size} titik · Siap mengikuti jalan"
                    }
                    Txt(routeSubtitle, 12, color = if (DevFatigueState.routeFailed) Color(0xFF9A2D22) else OnboardingGreen)
                }
                Switch(
                    checked = DevFatigueState.syntheticTrackEnabled,
                    onCheckedChange = { DevFatigueState.syntheticTrackEnabled = it },
                    modifier = Modifier.testTag("dev-synthetic-track"),
                )
            }
            DevFatigueState.waypoints.forEachIndexed { idx, wp ->
                val letter = ('A' + idx).toString()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = OnboardingFog,
                    border = BorderStroke(1.dp, Color(0xFFD7E4D9)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(26.dp).background(OnboardingGreen, CircleShape), contentAlignment = Alignment.Center) {
                            Txt(letter, 12, true, Color.White)
                        }
                        Column(Modifier.weight(1f)) {
                            Txt(wp.name, 13, true, max = 1)
                            Txt("${String.format(Locale.US, "%.4f", wp.lat)}, ${String.format(Locale.US, "%.4f", wp.lon)}", 10, color = Color(0xFF4F6255))
                        }
                        TextButton(onClick = { editingWaypointIndex = idx }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Txt("Ubah", 12, true, OnboardingGreen)
                        }
                        if (DevFatigueState.waypoints.size > 2) {
                            TextButton(
                                onClick = {
                                    DevFatigueState.waypoints = DevFatigueState.waypoints.filterIndexed { i, _ -> i != idx }
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) { Txt("✕", 12, true, Color(0xFF9A2D22)) }
                        }
                    }
                }
            }
            if (DevFatigueState.routeFailed) {
                OutlinedButton(
                    onClick = { DevFatigueState.routeRetryToken++ },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Txt("Muat ulang rute mengikuti jalan", 12, true, OnboardingGreen) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (DevFatigueState.waypoints.size < 8) {
                    OutlinedButton(
                        onClick = { editingWaypointIndex = DevFatigueState.waypoints.size },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) { Txt("+ Tambah Titik", 12, true, OnboardingGreen) }
                }
                OutlinedButton(
                    onClick = { DevFatigueState.waypoints = DEFAULT_BOGOR_WAYPOINTS },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) { Txt("Reset A–E Bogor", 12, true, Color(0xFF4F6255)) }
            }
        }

        DevCard("C. Konteks & Jam Rawan") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Jam Rawan (00.00 - 06.00 WIB)", 14, modifier = Modifier.weight(1f))
                Switch(
                    checked = draft.nightPeak,
                    onCheckedChange = { DevFatigueState.draft = draft.copy(nightPeak = it) },
                    modifier = Modifier.testTag("dev-night-peak"),
                )
            }
        }

        DevCard("Tes Notifikasi & Modal") {
            Txt("Kirim notifikasi & uji modal peringatan langsung di aplikasi.", 12, color = Color(0xFF4F6255))
            OutlinedButton(
                onClick = {
                    sendTestNotification(
                        9101,
                        "☀️💧 Cuaca akan panas · Bawa minum",
                        "☀️ Suhu diperkirakan terik. Siapkan air minum yang cukup saat berkendara.",
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("dev-notif-heat"),
            ) { Txt("☀️💧 Tes Pengingat Panas (Bawa Minum)", 13, true, OnboardingGreen) }
            OutlinedButton(
                onClick = {
                    sendTestNotification(
                        9102,
                        "🌧️☔ Prakiraan hujan · Siapkan jas hujan",
                        "🌧️ Hujan diperkirakan turun sebentar lagi. Siapkan jas hujan sebelum jalan.",
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("dev-notif-rain"),
            ) { Txt("🌧️☔ Tes Pengingat Hujan (Jas Hujan)", 13, true, OnboardingGreen) }
            OutlinedButton(
                onClick = {
                    val durMs = (calculation.rideTotalMinutes * 60_000L).coerceAtLeast(TRIP_REST_MS + 138_000L)
                    ReminderEvents.triggerTestWork(context, durMs)
                    close()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("dev-notif-rest"),
            ) { Txt("⚠️ Tes Notifikasi & Modal Bahaya Kelelahan (3 Jam)", 13, true, Color(0xFFC94A29)) }
            OutlinedButton(
                onClick = {
                    sendTestNotification(
                        9104,
                        "🛋️ Apakah Anda sedang beristirahat?",
                        "🕒 Sahaya mendeteksi Anda tidak berpindah lokasi selama 10 menit terakhir.",
                    )
                    ReminderEvents.triggerTestStop(context, BOGOR_LAT, BOGOR_LON)
                    close()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("dev-notif-stop10"),
            ) { Txt("🛋️ Tes Deteksi Istirahat 10 Menit", 13, true, OnboardingGreen) }
            OutlinedButton(
                onClick = {
                    DevFatigueState.testHighFatigueEmailSignal++
                    close()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("dev-notif-email"),
            ) { Txt("📧 Tes Peringatan Email Kelelahan Tinggi", 13, true, Color(0xFFC94A29)) }
            notifFeedback?.let { Txt(it, 12, color = OnboardingGreen) }
        }

        Button(
            onClick = {
                if (DevFatigueState.apply(today)) {
                    if (calculation.rideTotalMinutes > 180 && calculation.restMinutes == 0) {
                        ReminderEvents.triggerTestWork(context, calculation.rideTotalMinutes * 60_000L)
                    }
                    close()
                }
            },
            enabled = calculation.result != null,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22B55E), contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("dev-apply"),
        ) {
            Txt("Terapkan Simulasi ke Aplikasi", 15, true, if (calculation.result != null) Color.White else Color(0xFF465A4C))
        }
        TextButton(onClick = DevFatigueState::reset, modifier = Modifier.fillMaxWidth().testTag("dev-reset")) {
            Txt("Reset ke Data Default", 14, true, Color(0xFF4F6255))
        }
    }

    editingWaypointIndex?.let { index ->
        val letter = ('A' + index).toString()
        val existing = DevFatigueState.waypoints.getOrNull(index)
        val fallbackAnchor = existing?.let { com.google.android.gms.maps.model.LatLng(it.lat, it.lon) }
            ?: DevFatigueState.waypoints.lastOrNull()?.let { com.google.android.gms.maps.model.LatLng(it.lat, it.lon) }
            ?: com.google.android.gms.maps.model.LatLng(BOGOR_LAT, BOGOR_LON)
        var query by remember(index) { mutableStateOf(existing?.name.orEmpty()) }
        var pickedLat by remember(index) { mutableStateOf(existing?.lat) }
        var pickedLon by remember(index) { mutableStateOf(existing?.lon) }
        var cameraTarget by remember(index) { mutableStateOf(fallbackAnchor) }
        var results by remember(index) { mutableStateOf(emptyList<HomeAddressSuggestion>()) }
        var searching by remember(index) { mutableStateOf(false) }
        var suppressAuto by remember(index) { mutableStateOf(false) }
        var err by remember(index) { mutableStateOf("") }

        LaunchedEffect(query) {
            if (suppressAuto) {
                suppressAuto = false
                return@LaunchedEffect
            }
            val q = query.trim()
            if (q.length < 3) {
                results = emptyList()
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(400)
            searching = true
            try {
                results = lookup.search(q)
                err = if (results.isEmpty()) "Tempat belum ditemukan. Coba kata kunci lain atau ketuk peta langsung." else ""
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                results = emptyList()
            } finally {
                searching = false
            }
        }

        androidx.compose.ui.window.Dialog(
            onDismissRequest = { editingWaypointIndex = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), color = OnboardingFog) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = { editingWaypointIndex = null }) { Txt("‹ Batal", 14, true) }
                        Txt("Pilih Titik $letter di Peta", 17, true)
                        Spacer(Modifier.width(56.dp))
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it.take(120) },
                            label = { Txt("Cari tempat di Bogor (mis. IPB Dramaga)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                TextButton(
                                    enabled = query.trim().length >= 2 && !searching,
                                    onClick = {
                                        searching = true
                                        err = ""
                                        scope.launch {
                                            try {
                                                val found = lookup.search(query.trim())
                                                results = found
                                                if (found.isEmpty()) {
                                                    err = "Tempat tidak ditemukan. Ketuk peta langsung untuk menaruh titik."
                                                } else {
                                                    val pos = lookup.locate(found.first())
                                                    if (pos != null) {
                                                        pickedLat = pos.latitude
                                                        pickedLon = pos.longitude
                                                        cameraTarget = pos
                                                        suppressAuto = true
                                                        query = found.first().label.substringBefore(',').trim().ifBlank { found.first().label }
                                                        results = emptyList()
                                                    }
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: Exception) {
                                                err = "Pencarian gagal. Ketuk peta langsung."
                                            } finally {
                                                searching = false
                                            }
                                        }
                                    },
                                ) { Txt(if (searching) "..." else "Cari", 12, true, OnboardingGreen) }
                            },
                        )
                        if (err.isNotBlank()) Txt(err, 12, color = Color(0xFF9A2D22))
                        if (results.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, Color(0xFFD7E4D9)),
                                shadowElevation = 3.dp,
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    results.take(4).forEachIndexed { idx, suggestion ->
                                        if (idx > 0) HorizontalDivider(color = Color(0xFFE9EEEB))
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .clickable {
                                                    searching = true
                                                    scope.launch {
                                                        try {
                                                            val pos = lookup.locate(suggestion)
                                                            if (pos != null) {
                                                                pickedLat = pos.latitude
                                                                pickedLon = pos.longitude
                                                                cameraTarget = pos
                                                                suppressAuto = true
                                                                query = suggestion.label.substringBefore(',').trim().ifBlank { suggestion.label }
                                                                results = emptyList()
                                                                err = ""
                                                            } else err = "Koordinat belum tersedia."
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (_: Exception) {
                                                            err = "Gagal memuat lokasi."
                                                        } finally {
                                                            searching = false
                                                        }
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            NavGlyph(3, OnboardingGreen)
                                            Txt(suggestion.label, 13, modifier = Modifier.weight(1f), max = 2)
                                        }
                                    }
                                }
                            }
                        }
                        Txt("Pilih dari saran atau ketuk langsung di peta. Rute akan otomatis mengikuti jalan raya.", 11, color = Color(0xFF4F6255))
                    }
                    Gap(6)
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (context.googleMapsReady()) {
                            val camera = com.google.maps.android.compose.rememberCameraPositionState {
                                position = com.google.android.gms.maps.model.CameraPosition.fromLatLngZoom(cameraTarget, 15f)
                            }
                            LaunchedEffect(cameraTarget) {
                                camera.animate(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(cameraTarget, 15f))
                            }
                            com.google.maps.android.compose.GoogleMap(
                                modifier = Modifier.fillMaxSize(),
                                cameraPositionState = camera,
                                onMapClick = { latLng ->
                                    pickedLat = latLng.latitude
                                    pickedLon = latLng.longitude
                                    if (query.isBlank()) query = "Titik $letter"
                                    results = emptyList()
                                    err = ""
                                },
                                uiSettings = com.google.maps.android.compose.MapUiSettings(mapToolbarEnabled = false),
                            ) {
                                val existingLine = if (DevFatigueState.hasCurrentRoadRoute()) DevFatigueState.routedPath else emptyList()
                                if (existingLine.size >= 2) {
                                    com.google.maps.android.compose.Polyline(
                                        points = existingLine.map { com.google.android.gms.maps.model.LatLng(it.first, it.second) },
                                        color = Color(0xFF1BA75F),
                                        width = 9f,
                                    )
                                }
                                if (pickedLat != null && pickedLon != null) {
                                    val pinPos = com.google.android.gms.maps.model.LatLng(pickedLat!!, pickedLon!!)
                                    com.google.maps.android.compose.Marker(
                                        state = com.google.maps.android.compose.rememberUpdatedMarkerState(pinPos),
                                        title = query.ifBlank { "Titik $letter" },
                                        icon = com.google.android.gms.maps.model.BitmapDescriptorFactory.defaultMarker(
                                            com.google.android.gms.maps.model.BitmapDescriptorFactory.HUE_GREEN
                                        ),
                                    )
                                }
                            }
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Txt("Google Maps belum tersedia.", 13)
                            }
                        }
                    }
                    Surface(color = Color.White, shadowElevation = 6.dp) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (pickedLat != null && pickedLon != null) {
                                Txt(
                                    "Titik $letter: ${query.ifBlank { "Titik $letter" }} (${String.format(Locale.US, "%.4f", pickedLat)}, ${String.format(Locale.US, "%.4f", pickedLon)})",
                                    12,
                                    true,
                                    OnboardingGreen,
                                )
                            }
                            Button(
                                onClick = {
                                    val la = pickedLat ?: return@Button
                                    val lo = pickedLon ?: return@Button
                                    val wp = DevWaypoint(query.trim().ifBlank { "Titik $letter" }, la, lo)
                                    val list = DevFatigueState.waypoints.toMutableList()
                                    if (index < list.size) list[index] = wp else list.add(wp)
                                    DevFatigueState.waypoints = list
                                    editingWaypointIndex = null
                                },
                                enabled = pickedLat != null && pickedLon != null,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22B55E), contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Txt("Simpan Titik $letter & Ikuti Jalan", 14, true, if (pickedLat != null) Color.White else Color(0xFF465A4C))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DevCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFD7E4D9)),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) Txt(title, 17, true)
            content()
        }
    }
}

@Composable
private fun DevDurationRow(
    label: String, hours: String, minutes: String, tag: String, error: String?,
    onHours: (String) -> Unit, onMinutes: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(label, 14, modifier = Modifier.weight(1f))
        OutlinedTextField(hours, onHours, Modifier.width(56.dp).testTag("$tag-hours"), singleLine = true, shape = RoundedCornerShape(10.dp), isError = error != null)
        Txt("jam", 12)
        OutlinedTextField(minutes, onMinutes, Modifier.width(56.dp).testTag("$tag-minutes"), singleLine = true, shape = RoundedCornerShape(10.dp), isError = error != null)
        Txt("menit", 12)
    }
    if (error != null) Txt(error, 11, color = Color(0xFF9A2D22))
}

private const val DEV_NOTIF_CHANNEL = "driver_check_ins"

private fun postDevTestNotification(context: Context, id: Int, title: String, body: String): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    if (!manager.areNotificationsEnabled()) return false
    manager.createNotificationChannel(
        NotificationChannel(DEV_NOTIF_CHANNEL, "Pengingat Pengemudi", NotificationManager.IMPORTANCE_DEFAULT)
    )
    return try {
        val notification = Notification.Builder(context, DEV_NOTIF_CHANNEL)
            .setSmallIcon(R.drawable.sahaya_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
        true
    } catch (_: SecurityException) {
        false
    }
}
