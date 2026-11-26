package id.sahaya.app

import android.Manifest
import android.os.Build
import androidx.core.content.ContextCompat
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Leaf = Color(0xFF2EC466)
private val Mint = Color(0xFF8CE9AD)
private val Fog = Color(0xFFF4F7F4)
private val Ink = Color(0xFF1A2E22)
private val Deep = Color(0xFF11663B)
private val Muted = Color(0xFF465A4C)
private val Line = Color(0xFFD7E4D9)
private val Pale = Color(0xFFDFF4E4)
@OptIn(ExperimentalTextApi::class)
private val Jakarta = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(750)))
)
private val tabs = listOf("Beranda", "Kondisi", "Kinerja", "Maps", "Pengaturan")
private val days = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
private val ageOptions = listOf("18–24 tahun", "25–35 tahun", "36 tahun ke atas")
private val appsOptions = listOf("Gojek", "Grab", "Aplikasi lain")
private val tenureOptions = listOf("Kurang dari 1 tahun", "1–3 tahun", "Lebih dari 3 tahun")
private data class Step(val title: String, val help: String, val art: Int)
private val steps = listOf(
    Step("Selamat datang", "Teman di perjalanan kerja kamu.", R.drawable.v3_welcome),
    Step("Siapa namamu?", "Pakai nama panggilan yang kamu sukai.", R.drawable.v3_name),
    Step("Berapa usiamu?", "Pilih rentang usia atau lewati langkah ini.", R.drawable.v3_age),
    Step("Pakai aplikasi apa?", "Pilih semua aplikasi ojol yang kamu pakai.", R.drawable.v3_apps),
    Step("Sudah berapa lama narik?", "Pilih yang paling sesuai dengan pengalamanmu.", R.drawable.v3_tenure),
    Step("Area kerja di mana?", "Pilih wilayah untuk peta dan info setempat.", R.drawable.v3_area),
    Step("Kapan biasanya narik?", "Pilih hari dan jam rutin. Bisa diubah nanti.", R.drawable.v3_schedule),
    Step("Pengaturan izin", "Pilih izin yang ingin kamu aktifkan.", R.drawable.v3_privacy)
)

class MainActivity : FragmentActivity() {
    companion object { internal var visible=false; private set }
    override fun onPause() { visible=false; super.onPause() }

    private var reminderOpen by mutableIntStateOf(0)
    private var prepOpen by mutableStateOf(false)
    internal var stopContribution by mutableStateOf<ReminderEvent?>(null)
        private set

    internal fun consumeStopContribution(): ReminderEvent? = stopContribution.also { stopContribution = null }

    private fun openStopContribution(intent: Intent?) {
        if (intent?.action != ReminderEvents.ACTION_MARK_STOP) return
        val item = ReminderEvents.takeStopContribution(this, intent)
        intent.action = null
        if (item != null) {
            stopContribution = item
            prepOpen = false
            reminderOpen++
        }
    }
    override fun onResume() {
        super.onResume()
        visible=true
        val work=getSharedPreferences("work", MODE_PRIVATE)
        if (work.getBoolean("fatigue_example_location_seen",false) && !hasMapLocationPermission())
            work.edit().putBoolean("fatigue_example_retired",true).apply()
        if (hasMapLocationPermission()) work.edit().putBoolean("fatigue_example_location_seen",true).apply()
        TripStore.scope.launch {
            val sleep=work.getBoolean(FATIGUE_SLEEP_OPT_IN,false) && fatigueCanReadSleep(this@MainActivity)
            if (work.getBoolean("fatigue_example_sleep_seen",false) && !sleep) work.edit().putBoolean("fatigue_example_retired",true).apply()
            if (sleep) work.edit().putBoolean("fatigue_example_sleep_seen",true).apply()
        }
        TrackingStarter.sync(this)
        TrackingStarter.startVisible(this)
        ScheduleReminder.sync(this)
        if (getSharedPreferences("work", MODE_PRIVATE).trackingAllowed()) TripStore.scope.launch { runCatching { TripNotices.restore(this@MainActivity) } }
        if (intent?.action==TrackingStarter.OPEN) { TrackingStarter.handleTap(this,intent); intent.action=null }
        ReminderEvents.setForeground(this, true)
    }
    override fun onStop() {
        ReminderEvents.setForeground(this, false)
        super.onStop()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action==TrackingStarter.OPEN && visible) { TrackingStarter.handleTap(this,intent); intent.action=null }
        if (intent.action==ScheduleReminder.OPEN_PREP) { prepOpen=true; reminderOpen++ }
        if (ReminderEvents.handleTap(this, intent)) reminderOpen++
        openStopContribution(intent)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(0xFFF4F7F4.toInt(), 0xFFF4F7F4.toInt()), navigationBarStyle = SystemBarStyle.light(0xFFFFFFFF.toInt(), 0xFFF4F7F4.toInt()))
        val prefs = getSharedPreferences("work", MODE_PRIVATE)
        if (!prefs.contains(TRACKING_ENABLED)) prefs.edit().putBoolean(TRACKING_ENABLED, true).apply()
        ScheduleReminder.sync(this)
        if (intent?.action==ScheduleReminder.OPEN_PREP) { prepOpen=true; reminderOpen++ }
        if (ReminderEvents.handleTap(this, intent)) reminderOpen++
        openStopContribution(intent)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Leaf, onPrimary = Ink, surface = Color.White, background = Fog, onSurface = Ink, secondaryContainer = Mint)) {
            Surface(color = Fog, modifier = Modifier.fillMaxSize()) { Sahaya(prefs, reminderOpen) }
            if (prepOpen) PrepChecklist(prefs) { prepOpen=false }
        } }
    }
}

internal fun SharedPreferences.profile() = ProfileDraft(
    name = getString("name", "").orEmpty(), age = getInt("age", -1), apps = getInt("apps", 0),
    tenure = getInt("tenure", -1), area = getString("area", "Kota Bogor").orEmpty(),
    days = getString("days", "1,2,3,4,5").orEmpty().split(',').mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 1..7 } }
        .fold(0) { mask, n -> mask or (1 shl (n - 1)) },
    start = getString("start", "07:00").orEmpty(), end = getString("end", "17:00").orEmpty()
)
private fun SharedPreferences.save(p: ProfileDraft) {
    edit().putString("name", p.name.trim()).putInt("age", p.age).putInt("apps", p.apps).putInt("tenure", p.tenure)
        .putString("area", p.area.trim()).putString("days", (1..7).filter { p.days and (1 shl (it - 1)) != 0 }.joinToString(","))
        .putString("start", p.start).putString("end", p.end).putBoolean("onboarded_v3", true).apply()
}

@Composable private fun Sahaya(prefs: SharedPreferences, reminderOpen: Int) {
    val context = LocalContext.current
    val account = remember(context) { SahayaAccount.open(context) }
    val accountUser = rememberAccountUser(account)
    var login by rememberSaveable { mutableStateOf(false) }
    var manageAccount by rememberSaveable { mutableStateOf(false) }

    var profile by remember { mutableStateOf(prefs.profile()) }
    var draft by rememberSaveable(stateSaver = listSaver<ProfileDraft, Any>(
        save = { listOf(it.name, it.age, it.apps, it.tenure, it.area, it.days, it.start, it.end) },
        restore = { ProfileDraft(it[0] as String, it[1] as Int, it[2] as Int, it[3] as Int, it[4] as String, it[5] as Int, it[6] as String, it[7] as String) }
    )) { mutableStateOf(if (prefs.getBoolean("onboarded_v3", false)) profile else profile.copy(days = 0, start = "", end = "")) }
    var stage by rememberSaveable { mutableIntStateOf(if (prefs.getBoolean("onboarded_v3", false)) -1 else 0) }
    var splash by rememberSaveable { mutableStateOf(true) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editor by rememberSaveable { mutableIntStateOf(-1) }
    var areaEdit by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(accountUser?.uid) {
        if (accountUser == null) manageAccount = false
    }
    if (account != null && login) {
        AccountLogin(account, initial = false) {
            prefs.edit().putBoolean("account_intro_seen", true).apply()
            login = false
        }
        return
    }
    LaunchedEffect(reminderOpen) { if (reminderOpen > 0) { tab = 0; editor = -1 } }
    val finish = { prefs.save(draft); ScheduleReminder.sync(context); profile = prefs.profile(); stage = -1; editor = -1; areaEdit = false; TrackingStarter.startVisible(context) }
    LaunchedEffect(Unit) { if (splash) { delay(650); splash = false } }
    BackHandler(!splash && (stage > 0 || editor >= 0 || tab != 0)) {
        if (editor >= 0) { editor = -1; draft = profile; areaEdit = false }
        else if (stage > 0) { stage--; areaEdit = false }
        else tab = 0
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        when {
            splash -> Splash()
            stage >= 0 -> RedesignedOnboarding(stage, draft, { draft = it }, {
                prefs.edit().putBoolean(TRACKING_ENABLED, true).putBoolean("places_consent", true).remove(TRACKING_PAUSED).apply()
            }, { if (stage > 0) stage-- }, { stage++ }, { home, contact ->
                HomeLocationStore.save(context, home)
                if (contact != null) EmergencyContactStore.save(context, contact)
                val editPrefs = prefs.edit().remove(TRACKING_PAUSED)
                if (context.canNotify() && !prefs.contains(REMINDER_ENABLED)) editPrefs.putBoolean(REMINDER_ENABLED, true)
                if (context.hasMapLocationPermission()) editPrefs.putBoolean(TRACKING_ENABLED, true).putBoolean("places_consent", true)
                if (!prefs.contains("fatigue_example_day")) editPrefs.putString("fatigue_example_day", java.time.LocalDate.now(FATIGUE_WIB).toString())
                editPrefs.apply()
                finish()
                ScheduleReminder.sync(context)
                TrackingStarter.sync(context)
                TrackingStarter.startVisible(context)
            })
            editor >= 0 -> {
                val i = if (editor >= 0) editor else stage
                key(i, editor >= 0) {
                    Onboarding(i, draft, { draft = it }, areaEdit, { areaEdit = it }, editor >= 0,
                        onBack = { if (editor >= 0) { editor = -1; draft = profile } else if (stage > 0) stage--; areaEdit = false },
                        onNext = {
                            when {
                                i == 7 -> { finish(); tab = 4 }
                                editor >= 0 -> finish()
                                else -> { stage++; areaEdit = false }
                            }
                        }, onSkip = {
                            if (i == 2) { draft = draft.copy(age = -1); if (editor >= 0) finish() else stage++ }
                            if (i == 7) finish()
                        })
                }
            }
            else -> Dashboard(profile, tab, { tab = it }, prefs, reminderOpen,
                edit = { editor = it; draft = profile; areaEdit = profile.area != "Kota Bogor" },
                onInfo = { notice = it }, accountUser = accountUser,
                onAccount = if (account != null) ({ if (accountUser == null) login = true else manageAccount = true }) else null)
        }
    }
    if (manageAccount && account != null && accountUser != null) AccountSettings(account, accountUser) { manageAccount = false }
    notice?.let { msg ->
        AlertDialog(onDismissRequest = { notice = null }, title = { Txt("SAHAYA", 19, true) }, text = { Txt(msg, 14) },
            confirmButton = { TextButton(onClick = { notice = null; if (stage == 7) finish() }) { Txt(if (stage == 7) "Lanjut tanpa izin" else "Tutup", 13, true) } })
    }
}

@Composable internal fun Txt(t: String, z: Int = 14, bold: Boolean = false, color: Color = Ink, modifier: Modifier = Modifier, max: Int = Int.MAX_VALUE) {
    Text(t, modifier, style = TextStyle(color = color, fontFamily = Jakarta, fontSize = z.sp, lineHeight = (z * 1.28f).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal), maxLines = max, overflow = TextOverflow.Ellipsis)
}
@Composable internal fun Gap(n: Int) = Spacer(Modifier.height(n.dp))
@Composable internal fun Art(id: Int, modifier: Modifier, desc: String? = null, scale: ContentScale = ContentScale.Fit) = Image(painterResource(id), desc, modifier, contentScale = scale)
@Composable private fun Chip(text: String, fill: Color = Pale) {
    Box(Modifier.background(fill, RoundedCornerShape(7.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) { Txt(text, 10, true) }
}
@Composable internal fun Plate(modifier: Modifier = Modifier, fill: Color = Color.White, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(17.dp), color = fill, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) { Column(content = content) }
}
@Composable private fun Splash() {
    var big by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { big = true }
    val zoom by animateFloatAsState(if (big) 1f else 0.91f, tween(450), label = "splash logo")
    Box(Modifier.fillMaxSize().widthIn(max = 620.dp)) {
        Art(R.drawable.v3_wave, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(94.dp), scale = ContentScale.FillBounds)
        Column(Modifier.align(Alignment.Center).padding(bottom = 42.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Art(R.drawable.v3_helmet, Modifier.size(155.dp).scale(zoom), "Logo helm Sahaya")
            Txt("Sahaya", 55, true, Deep); Txt("Teman baik di perjalanan kerja.", 14)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Onboarding(i: Int, p: ProfileDraft, put: (ProfileDraft) -> Unit, areaEdit: Boolean, setAreaEdit: (Boolean) -> Unit, editing: Boolean, onBack: () -> Unit, onNext: () -> Unit, onSkip: () -> Unit) {
    val step = steps[i]
    Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (i > 0 || editing) TextButton(onClick = onBack, contentPadding = PaddingValues(end = 12.dp)) { Txt("‹  Kembali", 13, true) } else Txt("Sahaya", 13, true)
            if (!editing) Txt("${i + 1} / 8", 12, true)
        }
        if (!editing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(8) { k -> Box(Modifier.weight(1f).height(4.dp).background(if (k <= i) Deep else Line, RoundedCornerShape(2.dp))) } }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Gap(20)
            Box(Modifier.fillMaxWidth().height(166.dp).clip(RoundedCornerShape(24.dp)).background(Pale), contentAlignment = Alignment.Center) {
                Box(Modifier.size(137.dp).background(Color(0xFFC9F1D4), CircleShape)); Art(step.art, Modifier.size(155.dp, 144.dp))
            }
            Gap(18); Txt(step.title, 25, true); Gap(5); Txt(step.help, 13, color = Muted); Gap(24)
            when (i) {
                0 -> Plate(Modifier.fillMaxWidth()) { Column(Modifier.padding(15.dp)) { Txt("Kenali area dan ritme kerjamu.", 13, true); Gap(7); Txt("Atur informasi yang berguna saat narik.", 12, color = Muted) } }
                1 -> Field(p.name, { put(p.copy(name = it.take(24))) }, "Nama panggilan", Modifier.fillMaxWidth())
                2 -> ageOptions.forEachIndexed { j, s -> Pick(s, p.age == j) { put(p.copy(age = j)) }; Gap(7) }
                3 -> appsOptions.forEachIndexed { j, s -> val bit = 1 shl j; Pick(s, (p.apps and bit) != 0, check = true) { put(p.toggleApp(bit)) }; Gap(7) }
                4 -> tenureOptions.forEachIndexed { j, s -> Pick(s, p.tenure == j) { put(p.copy(tenure = j)) }; Gap(7) }
                5 -> {
                    Pick("Kota Bogor", !areaEdit) { setAreaEdit(false); put(p.copy(area = "Kota Bogor")) }; Gap(7)
                    Pick("Pilih wilayah lain", areaEdit) { setAreaEdit(true); put(p.copy(area = if (p.area == "Kota Bogor") "" else p.area)) }
                    if (areaEdit) { Gap(8); Field(p.area, { put(p.copy(area = it.take(35))) }, "Nama wilayah", Modifier.fillMaxWidth()) }
                }
                6 -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) { days.forEachIndexed { j, s ->
                        FilterChip(selected = p.days and (1 shl j) != 0, onClick = { put(p.copy(days = p.days xor (1 shl j))) }, label = { Txt(s, 11, true) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Mint), modifier = Modifier.heightIn(min = 48.dp))
                    } }
                    Gap(10)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TimePickerField("Mulai", p.start, { put(p.copy(start = it)) }, Modifier.weight(1f), separator = ':')
                        TimePickerField("Selesai", p.end, { put(p.copy(end = it)) }, Modifier.weight(1f), separator = ':')
                    }
                    if (!p.canAdvance(6)) { Gap(7); Txt("Pilih hari dan jam mulai serta selesai yang berbeda.", 12, color = Muted) }
                }
                7 -> SahayaPermissionPanel()
            }
            Gap(12)
        }
        Gap(6)
        Button(onClick = onNext, enabled = p.canAdvance(i), modifier = Modifier.fillMaxWidth().heightIn(min = 49.dp), shape = RoundedCornerShape(14.dp)) {
            Txt(when { editing -> "Simpan"; i == 0 -> "Kenalan dulu"; i == 7 -> "Selesai · Buka Pengaturan"; else -> "Lanjut" }, 14, true, if (p.canAdvance(i)) Ink else Muted)
        }
        if (i == 2 || i == 7) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextButton(onClick = onSkip) { Txt("Lewati dulu", 13, true, Deep) } } else Gap(10)
    }
}

@Composable private fun Field(value: String, set: (String) -> Unit, label: String, modifier: Modifier) {
    OutlinedTextField(value = value, onValueChange = set, label = { Txt(label, 12, color = Muted) }, singleLine = true,
        textStyle = TextStyle(fontFamily = Jakarta, color = Ink, fontSize = 15.sp), shape = RoundedCornerShape(13.dp), modifier = modifier)
}
@Composable private fun Pick(label: String, selected: Boolean, check: Boolean = false, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(if (selected) Pale else Color.White)
        .border(1.dp, if (selected) Deep else Line, RoundedCornerShape(13.dp)).selectable(selected, onClick = action, role = if (check) Role.Checkbox else Role.RadioButton)
        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 13, true, modifier = Modifier.weight(1f)); if (check) Txt(if (selected) "✓" else "□", 18, true, Deep)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun DataRefresh(active: Boolean, refresh: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    PullToRefreshBox(isRefreshing = active, onRefresh = refresh, modifier = modifier) { content() }
}

@Composable private fun Dashboard(p: ProfileDraft, tab: Int, navigate: (Int) -> Unit, prefs: SharedPreferences, reminderOpen: Int, edit: (Int) -> Unit, onInfo: (String) -> Unit,
    accountUser: com.google.firebase.auth.FirebaseUser?, onAccount: (() -> Unit)?) {
    val context = LocalContext.current
    val extras = rememberPlaceExtras()
    val community = rememberRestCommunity()
    var fatigueRefresh by remember { mutableIntStateOf(0) }
    var fatiguePanel by remember { mutableStateOf(false) }
    var fatigueDate by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var showHowCalculated by rememberSaveable { mutableStateOf(false) }
    var performanceDate by remember { mutableStateOf<String?>(null) }
    val liveFatigue = rememberFatigueLive(fatigueRefresh, true)
    var today by remember { mutableStateOf(java.time.LocalDate.now(FATIGUE_WIB)) }
    LaunchedEffect(Unit) { while (true) { today = java.time.LocalDate.now(FATIGUE_WIB); delay(15_000) } }
    LaunchedEffect(DevFatigueState.enabled) { if (!DevFatigueState.enabled) fatigueRefresh++ }
    val qa = fatigueQaResult(today)
    val devProjected = DevFatigueState.projectedFor(today)
    val sample: FatigueResult? = null
    val projected = devProjected ?: qa
    val devBreaks = if (devProjected != null) DevFatigueState.breaksFor(today) else emptyList()
    val fatigue = if (projected != null) liveFatigue.copy(result=projected, breaks=devBreaks, candidate=null, snapshots=emptyList()) else liveFatigue
    val summaryDay = fatigueDate ?: today
    val summaryStart = summaryDay.atStartOfDay(FATIGUE_WIB).toInstant().toEpochMilli()
    val summaryEnd = summaryDay.plusDays(1).atStartOfDay(FATIGUE_WIB).toInstant().toEpochMilli()
    val dao = remember { TripDatabase.open(context).trips() }
    val summaryIntervals by remember(summaryDay) { dao.watchRideIntervals(summaryStart, summaryEnd).catch { emit(emptyList()) } }.collectAsState(emptyList())
    val savedSummary by produceState(emptyList<FatigueSnapshotRow>(), summaryDay, fatigueRefresh) {
        value = try { dao.fatigueSnapshots(summaryStart, summaryEnd) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
    }
    BackHandler(fatigueDate != null || showHowCalculated) {
        if (fatigueDate != null) fatigueDate = null
        else showHowCalculated = false
    }
    if (fatiguePanel) FatigueDetailSheet(fatigue.result, fatigue.breaks,
        { fatiguePanel = false }, { fatiguePanel = false; fatigueDate = fatigue.result.at.atZone(FATIGUE_WIB).toLocalDate() }, example = false,
        onHowCalculated = {
            fatiguePanel = false
            fatigueDate = null
            showHowCalculated = true
            navigate(2)
        },
        onSaveManualSleep = if (devProjected == null && fatigue.result.sleepMinutes == null) ({ start, end ->
            ManualSleepStore.save(context, start, end, today)
            fatigueRefresh++
        }) else null,
        extra = {
            if (fatigue.result.rideMinutes == null && (fatigue.recordedMinutes ?: 0.0) > 0) Txt("Tercatat sebagian · ${fatigue.recordedMinutes?.toInt()} menit bergerak")
            FatigueConfirmBreak(fatigue) { fatigueRefresh++ }
        })
    var contribution by remember { mutableStateOf<Triple<Double, Double, Boolean>?>(null) }
    val activity = context as MainActivity
    LaunchedEffect(activity.stopContribution) {
        val stop = activity.consumeStopContribution()
        if (stop?.latitude != null && stop.longitude != null) {
            contribution = Triple(stop.latitude, stop.longitude, stop.simulated)
        }
    }
    var locationRequest by rememberSaveable { mutableIntStateOf(0) }
    var permissionDenied by remember { mutableStateOf(false) }
    val wantsLocation = tab in 0..3
    val position = rememberMapLocation(if (wantsLocation) locationRequest + 1 else 0)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        permissionDenied = result.values.none { it }
        if (!permissionDenied) locationRequest++
    }
    val performLocate: () -> Unit = {
        permissionDenied = false
        if (context.hasMapLocationPermission()) locationRequest++
        else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    val places by produceState<Result<List<BogorPlace>>?>(null, context) {
        value = conditionsResult { loadBogorPlaces(context) }
    }
    val scope = rememberCoroutineScope()
    val nearby = remember { NearbyUiState(context.applicationContext, scope) }
    var placesConsent by remember { mutableStateOf(prefs.getBoolean("places_consent", false)) }
    val setPlacesConsent: (Boolean) -> Unit = { placesConsent=it; prefs.edit().putBoolean("places_consent",it).apply() }
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var foreground by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle, prefs) {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> placesConsent=prefs.getBoolean("places_consent",false) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        val observer=androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event==androidx.lifecycle.Lifecycle.Event.ON_RESUME) foreground=true
            if (event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE) foreground=false
        }
        lifecycle.addObserver(observer)
        foreground=lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        onDispose { lifecycle.removeObserver(observer); prefs.unregisterOnSharedPreferenceChangeListener(listener); nearby.inputs(false,false,null) }
    }
    LaunchedEffect(foreground, placesConsent, position, nearby.community, wantsLocation) {
        nearby.inputs(foreground && wantsLocation && !nearby.community,placesConsent,position.location)
    }
    var pilotRefresh by remember { mutableIntStateOf(0) }
    var showReview by remember { mutableStateOf(false) }
    var showDrafts by remember { mutableStateOf(false) }
    var shownPublic by remember { mutableStateOf<PublicRestPlace?>(null) }
    val published by produceState(emptyList<PublicRestPlace>(), community, tab == 3, pilotRefresh) {
        if (community != null && tab == 3)
            kotlinx.coroutines.withTimeoutOrNull(12_000) { conditionsResult { community.published() } }?.getOrNull()?.let { value = it }
    }
    val publicById = published.associateBy { it.payload.place(it.id).id }
    val shown=visiblePlaces(nearby,places?.getOrNull().orEmpty() + publicById.values.map { it.payload.place(it.id) },extras,
        position.location?.latitude ?: BOGOR_LAT,
        position.location?.longitude ?: BOGOR_LON,false)
    var selectedCommunity by remember { mutableStateOf<PlaceDistance?>(null) }
    var editingCommunity by remember { mutableStateOf<BogorPlace?>(null) }
    val selectPlace: (PlaceDistance)->Unit = { result ->
        val publicPlace = publicById[result.place.id]
        if (publicPlace != null) shownPublic = publicPlace
        else if (result.google != null) nearby.openDetail(context as FragmentActivity,result.google.id)
        else selectedCommunity=result
    }
    var refresh by remember { mutableIntStateOf(0) }
    var fuelRefresh by remember { mutableIntStateOf(0) }
    var weatherDone by remember { mutableIntStateOf(-1) }
    var airDone by remember { mutableIntStateOf(-1) }
    var fuelDone by remember { mutableIntStateOf(-1) }
    val dashboardBusy = weatherDone != refresh || airDone != refresh
    val fuelBusy = fuelDone != fuelRefresh
    val pulling = refresh > 0 && dashboardBusy
    val refreshAll: () -> Unit = {
        if (!dashboardBusy && !fuelBusy) {
            refresh++
            fuelRefresh++
            pilotRefresh++
            if (nearby.refresh()) locationRequest++
        }
    }
    val weather by produceState<Result<BogorWeather>?>(null, refresh) {
        val request = refresh
        value = conditionsResult { loadBogorWeather(context, request > 0) }
        weatherDone = request
    }
    val hourlyWeather by produceState<Result<List<WeatherPeriod>>?>(null, refresh) {
        value = conditionsResult { loadHourlyBogorForecast() }
    }
    val air by produceState<Result<AirReading>?>(null, refresh) {
        val request = refresh
        value = conditionsResult { loadAirReading() }
        airDone = request
    }
    val fuel by produceState<Result<FuelPrices>?>(null, fuelRefresh) {
        val request = fuelRefresh
        val result = conditionsResult { loadWestJavaFuelPrices() }
        value = if (result?.isFailure == true && value?.isSuccess == true) value else result
        if (request > 0 && result?.isFailure == true) onInfo("Harga BBM belum bisa diperbarui.")
        fuelDone = request
    }
    Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().fillMaxHeight()) {
        if (fatigueDate != null) Box(Modifier.weight(1f)) {
            FatigueDailyScreen(fatigueDate!!, fatigue.result, recordedMinutes = fatigue.recordedMinutes,
                snapshots = if (projected != null && summaryDay == today) emptyList() else savedSummary,
                readings = DevFatigueState.timelineFor(fatigueDate!!),
                dayRideMinutes = if (devProjected != null && summaryDay == today) devProjected.rideMinutes else recordedRideMillis(summaryIntervals, summaryStart, summaryEnd)?.div(60_000.0),
                breaks = fatigue.breaks,
                pm25 = air?.getOrNull()?.pm25,
                example = false) { fatigueDate = null }
        } else key(tab) {
            if (tab == 0 || tab == 1) DataRefresh(pulling, refreshAll, Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                    Gap(10)
                    if (tab == 0) {
                        Home(p, navigate, weather, air, fuel, position, performLocate, permissionDenied, shown, selectPlace, fatigue.result, sample != null) {
                            fatigueRefresh++; fatiguePanel = true
                        }
                        HomePlaces(nearby, shown, extras, false, placesConsent,
                            { setPlacesConsent(it); if (it && position.location == null) performLocate() }, selectPlace, compact = true, photoRefresh = refresh)
                    } else Conditions(weather, hourlyWeather, air, fuel, fuelBusy, !dashboardBusy) { if (!fuelBusy) fuelRefresh++ }
                    Gap(12)
                }
            } else Column(Modifier.fillMaxWidth().weight(1f).then(if (tab == 4) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = if (tab == 2) 0.dp else 20.dp)) {
                if (tab != 2) Gap(10)
                when (tab) {
                    2 -> if (showHowCalculated) {
                        FatigueHowCalculatedScreen(fatigue.result) { showHowCalculated = false }
                    } else {
                        Performance(prefs, onInfo, position.location, performanceDate,
                            { performanceDate = it }, { fatigueRefresh++; fatigueDate = it }, fatigue.result, sample != null)
                    }
                    3 -> Maps(position, performLocate, permissionDenied, nearby, shown, extras, placesConsent,
                        { setPlacesConsent(it); if (it && position.location == null) performLocate() }, selectPlace, refresh, pulling, refreshAll,
                        onAdd = { contribution = position.location.let { Triple(it?.latitude ?: Double.NaN, it?.longitude ?: Double.NaN, false) } },
                        onReview = if (community != null) ({ showReview = true }) else null,
                        onDrafts = if (extras.records.any { it.isNew }) ({ showDrafts = true }) else null,
                        publicMarkers = if (!nearby.community) nearPublished(publicById.values, position.location, nearby.category) else emptyList())
                    4 -> Settings(p, prefs, edit, onInfo, placesConsent, { setPlacesConsent(false) }, accountUser, onAccount)
                }
                if (tab != 2) Gap(12)
            }
        }
        val restPlaces = shown
        val recommendations = restPlaces.filter { it.place.category in listOf(PlaceCategory.Food, PlaceCategory.Coffee, PlaceCategory.Shop) && it.meters <= 5_000 }.sortedBy { it.meters }.take(6)
        ReminderStrip(onPlaces = { nearby.restOnly=true; if (position.location==null) locationRequest++; nearby.restSuggestions(); navigate(3) },
            suggestions = recommendations, nearbyPlaces = restPlaces, origin = position.location, extras = extras,
            onChoose = { if (it.google != null) selectPlace(it) else selectedCommunity = it },
            onPause = { context.startService(Intent(context,DriveTracking::class.java).setAction(DriveTracking.PAUSE)) }) { lat, lon, simulated -> contribution = Triple(lat, lon, simulated) }
        var criticalContactAlert by remember { mutableStateOf<Pair<Int, EmergencyContact>?>(null) }
        var criticalAutoStatus by remember { mutableStateOf<AutoEmailResult?>(null) }
        var lastCriticalScore by remember { mutableStateOf<Int?>(null) }
        val liveScore = fatigue.result.parts.score
        LaunchedEffect(liveScore) {
            if (liveScore != null && liveScore > 90 && lastCriticalScore != liveScore) {
                val contact = EmergencyContactStore.read(context)
                if (contact.isActive) {
                    lastCriticalScore = liveScore
                    criticalAutoStatus = null
                    criticalContactAlert = liveScore to contact
                    postCriticalFatigueNotification(context, liveScore, contact)
                    criticalAutoStatus = sendAutomaticFatigueEmail(contact.email, contact.name.ifBlank { contact.relation }, p.name, liveScore)
                }
            } else if (liveScore == null || liveScore <= 90) {
                lastCriticalScore = null
            }
        }
        val testEmailSignal = DevFatigueState.testHighFatigueEmailSignal
        LaunchedEffect(testEmailSignal) {
            if (testEmailSignal > 0) {
                val saved = EmergencyContactStore.read(context)
                val target = if (saved.hasContact) saved.copy(enabled = true)
                else EmergencyContact("Keluarga", "Istri", "", enabled = true)
                val testScore = (liveScore ?: 92).coerceAtLeast(91)
                criticalAutoStatus = null
                criticalContactAlert = testScore to target
                postCriticalFatigueNotification(context, testScore, target)
                criticalAutoStatus = if (target.hasContact) {
                    sendAutomaticFatigueEmail(target.email, target.name.ifBlank { target.relation }, p.name, testScore)
                } else {
                    AutoEmailResult(false, "Isi Email Orang Tercinta di Pengaturan terlebih dahulu untuk mengetes pengiriman otomatis.")
                }
            }
        }
        criticalContactAlert?.let { (alertScore, contact) ->
            CriticalFatigueContactSheet(p.name, alertScore, contact, criticalAutoStatus) { criticalContactAlert = null }
        }
        if (tab == 0) {
            val data = weather?.getOrNull()?.takeUnless { it.refreshFailed || it.selected == null }
            val rain = data?.upcoming?.take(1)?.firstOrNull { it.description.contains("hujan", true) }
            if (rain != null) Row(Modifier.fillMaxWidth().background(Color(0xFFFFE7CB)).clickable { navigate(1) }
                .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                NavGlyph(12, Color(0xFF864800))
                Spacer(Modifier.width(8.dp))
                Txt("Kabar Lokal: ${rain.description}, ${rain.time.format(DateTimeFormatter.ofPattern("HH.mm"))} WIB di Paledang · Prakiraan BMKG", 11)
            }
        }
        HorizontalDivider(color = Line)
        Row(Modifier.fillMaxWidth().background(Color.White), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { j, label ->
                Column(Modifier.weight(1f).heightIn(min = 55.dp).selectable(tab == j && fatigueDate == null, role = Role.Tab, onClick = {
                    fatigueDate = null
                    fatiguePanel = false
                    showHowCalculated = false
                    navigate(j)
                }).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.height(27.dp), contentAlignment = Alignment.Center) { NavGlyph(if (j == 4) 10 else if (j == 2 && tab == j) 16 else j, if (tab == j) Deep else Ink) }
                    Txt(label, if (j == tabs.lastIndex) 10 else 11, tab == j, if (tab == j) Deep else Ink, max = 1)
                }
            }
        }
    }

    selectedCommunity?.let { result ->
        PlaceDetailsDialog(result,extras,position.location,{selectedCommunity=null}) {
            selectedCommunity=null; editingCommunity=result.place
        }
    }
    val known = shown.map { it.place } + extras.contributedPlaces() + publicById.values.map { it.payload.place(it.id) }
    editingCommunity?.let { place -> PlaceContributionDialog(extras,place,place.latitude,place.longitude,false,
        community = community, nearby = known, onExisting = { editingCommunity = it }) { editingCommunity=null } }
    if (showReview && community != null) RestReviewDialog(community, { pilotRefresh++ }) { showReview = false }
    if (showDrafts) RestDraftsDialog(extras.records.filter { it.isNew }, { showDrafts = false }) {
        showDrafts = false
        editingCommunity = it
    }
    shownPublic?.let { RestPublishedDialog(it) { shownPublic = null } }
    contribution?.let { (lat, lon, simulated) ->
        PlaceContributionDialog(extras, null, lat, lon, simulated, community = community, nearby = known,
            onExisting = { contribution = null; editingCommunity = it }) { contribution = null }
    }
}

@Composable private fun Home(
    p: ProfileDraft, nav: (Int) -> Unit, weather: Result<BogorWeather>?, air: Result<AirReading>?, fuel: Result<FuelPrices>?,
    position: MapLocationState, requestPermission: () -> Unit, permissionDenied: Boolean,
    places: List<PlaceDistance>, selectPlace: (PlaceDistance) -> Unit,
    fatigue: FatigueResult, example: Boolean, openFatigue: () -> Unit
) {
    val tracking by DriveTracking.status.collectAsState()
    val homeSide by DriveTracking.homeSide.collectAsState()
    val homeContext = LocalContext.current
    val homePrefs = remember { homeContext.getSharedPreferences("work", android.content.Context.MODE_PRIVATE) }
    var selected by remember { mutableStateOf(homePrefs.trackingAllowed()) }
    DisposableEffect(homePrefs) {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> selected=homePrefs.trackingAllowed() }
        homePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { homePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val homeReady = selected && HomeLocationStore.read(homeContext)?.gated == true
    val weatherNow = weather?.getOrNull()?.selected
    val reading = air?.getOrNull()
    val prices = fuel?.getOrNull()?.prices.orEmpty().map { it.rupiah }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Txt(p.name.takeIf { it.isNotBlank() }?.let { "Halo, $it" } ?: "Selamat datang", 28, true, max = 2)
            Box(Modifier.clip(CircleShape).background(if (tracking == TrackingStatus.Ready) Mint else Pale)
                .clickable(role = Role.Button) { nav(2) }.padding(horizontal = 11.dp, vertical = 6.dp)) {
                Txt(when (tracking) {
                    TrackingStatus.Ready -> "Pencatatan otomatis aktif"
                    TrackingStatus.Waiting -> "Menunggu GPS"
                    TrackingStatus.Paused -> "Pencatatan dijeda"
                    TrackingStatus.Error -> "GPS belum aktif"
                    TrackingStatus.Off -> if (homeReady) "Siap · ${if (homeSide == HomeSide.Inside) "Di rumah" else "Menunggu GPS"}" else "Pencatatan nonaktif"
                }, 11, true, Deep, max = 1)
            }
        }
        Box(Modifier.widthIn(min = 148.dp, max = 164.dp)) { FatigueScoreBadge(fatigue, example, openFatigue) }
    }
    Gap(12)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        HomeWeatherMetric(weatherNow?.let { "${it.temperature}°C" }, weatherNow?.description, Modifier.weight(1f)) { nav(1) }
        HomeMetric("Polusi Udara", reading?.let { "${it.pm25.toInt()}" }, reading?.let { "µg/m³ · PM2.5" }, R.drawable.v3_air, Modifier.weight(1f)) { nav(1) }
        val short = NumberFormat.getNumberInstance(indonesia).apply { maximumFractionDigits = 1 }
        HomeMetric("Harga BBM", if (prices.isEmpty()) null else "Rp${short.format(prices.min() / 1000.0)}–${short.format(prices.max() / 1000.0)}", if (prices.isEmpty()) null else "Ribu/L · Jabar", R.drawable.v3_fuel, Modifier.weight(1f)) { nav(1) }
    }
    Gap(12)
    val location = position.location
    var mapFailed by remember { mutableStateOf(false) }
    var mapReady by remember { mutableStateOf(false) }
    var mapAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(mapAttempt, mapReady, location != null) { if (!mapReady && location != null) { delay(12_000); mapFailed = true } }
    ReferenceCard(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(200.dp).background(Pale)) {
            key(mapAttempt) {
                SahayaGoogleMap(0, { mapReady = true; mapFailed = false }, { mapFailed = true }, places.take(4), selectPlace,
                    Modifier.fillMaxSize(), location, preview = true)
            }
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.54f).background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.94f), Color.White.copy(alpha = 0.78f), Color.Transparent))
            ))
            Column(Modifier.align(Alignment.TopStart).padding(12.dp)) {
                Txt("Lokasi Kamu", 17, true)
                Txt("Hanya terlihat oleh Anda", 11, color = Muted)
            }
            if (location == null) Box(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) { MapAccess(position, permissionDenied, requestPermission) }
            if (mapFailed) TextButton(onClick = { mapFailed = false; mapReady = false; mapAttempt++ }, modifier = Modifier.align(Alignment.Center).background(Color.White, RoundedCornerShape(12.dp))) { Txt("Coba lagi", 12, true, Deep) }
            TextButton(onClick = { nav(3) }, modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)) {
                Text("Buka peta", style = TextStyle(color = Deep, fontFamily = Jakarta, fontSize = 13.sp, fontWeight = FontWeight.Bold, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
            }
        }
    }
    Gap(11)
}

@Composable private fun ReferenceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) { Column(content = content) }
}

@Composable private fun HomeWeatherMetric(value: String?, description: String?, modifier: Modifier, open: () -> Unit) {
    Surface(
        modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = open),
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
    ) {
        Box(Modifier.fillMaxSize()) {
            WeatherPatternBackground(description, Modifier.matchParentSize())
            Column(Modifier.fillMaxHeight().padding(10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Txt("Cuaca", 12, true, max = 1)
                Gap(4)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt(value ?: "—", 18, true, modifier = Modifier.weight(1f), max = 1)
                    Spacer(Modifier.width(2.dp))
                    WeatherGlyph(description, 26.dp)
                }
                Gap(4)
                Txt(description ?: "Belum tersedia", 10, color = Muted, max = 1)
            }
        }
    }
}

@Composable private fun HomeMetric(title: String, value: String?, note: String?, art: Int, modifier: Modifier, open: () -> Unit) {
    ReferenceCard(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = open)) {
        Column(Modifier.fillMaxHeight().padding(10.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Txt(title, 12, true, max = 1)
            Gap(4)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Txt(value ?: "—", if (title == "Harga BBM") 14 else 18, true, modifier = Modifier.weight(1f), max = 1)
                Spacer(Modifier.width(2.dp))
                Art(art, Modifier.size(24.dp))
            }
            Gap(4)
            Txt(note ?: "Belum tersedia", 10, color = Muted, max = 1)
        }
    }
}

@Composable private fun MapAccess(position: MapLocationState, denied: Boolean, requestPermission: () -> Unit) {
    val context = LocalContext.current
    when {
        denied -> TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }) { Txt("Izin lokasi", 13, true, Deep) }
        !context.hasMapLocationPermission() -> TextButton(onClick = requestPermission) { Txt("Izinkan lokasi", 13, true, Deep) }
        position.gpsDisabled -> TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Txt("Aktifkan GPS", 13, true, Deep) }
        else -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

private suspend fun <T> conditionsResult(load: suspend () -> T): Result<T> = try {
    Result.success(load())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}

private val indonesia = Locale.forLanguageTag("id-ID")
private val priceDate = DateTimeFormatter.ofPattern("d MMMM uuuu", indonesia)

@Composable private fun WeatherPair(weather: Result<BogorWeather>?, air: Result<AirReading>?) {
    val period = weather?.getOrNull()?.selected
    val reading = air?.getOrNull()
    val band = reading?.let { airBand(it.pm25) }
    var guide by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(17.dp), color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
            Box(Modifier.fillMaxSize()) {
                WeatherPatternBackground(period?.description, Modifier.matchParentSize())
                Column(Modifier.padding(11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Txt("Cuaca", 12, true, modifier = Modifier.weight(1f))
                        WeatherGlyph(period?.description, 32.dp)
                    }
                    Gap(6)
                    if (period != null) {
                        Txt("${period.temperature}°C", 24, true)
                        Txt(period.description, 12, true)
                    } else Txt(if (weather == null) "—" else "Belum tersedia", 12)
                }
            }
        }
        Plate(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.padding(11.dp)) {
                ConditionsCardTitle("Kualitas udara", R.drawable.v3_air)
                Gap(6)
                if (reading != null && band != null) {
                    val number = remember { NumberFormat.getIntegerInstance(indonesia) }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Txt(number.format(reading.pm25), 24, true, modifier = Modifier.alignByBaseline())
                        Txt("µg/m³", 11, color = Muted, modifier = Modifier.alignByBaseline())
                    }
                    Txt(band.label, 12, true, airBandColor(band))
                } else Txt(if (air == null) "—" else "Belum tersedia", 12)
                TextButton(onClick = { guide = true }, contentPadding = PaddingValues(0.dp)) {
                    Txt("Panduan udara", 12, true, Deep)
                }
            }
        }
    }
    if (guide) androidx.compose.ui.window.Dialog(
        onDismissRequest = { guide = false },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = Fog) {
            AirQualityGuideScreen(reading?.pm25) { guide = false }
        }
    }
}

private fun airBandColor(band: AirBand): Color = when (band) {
    AirBand.Clean -> Deep
    AirBand.Fair -> Color(0xFF795300)
    AirBand.Dirty -> Color(0xFFA02A22)
}

@Composable private fun ConditionsCardTitle(title: String, art: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Txt(title, 12, true, modifier = Modifier.weight(1f))
        Art(art, Modifier.size(30.dp))
    }
}

@Composable private fun Header(title: String, sub: String) { Txt(title, 30, true); Gap(4); Txt(sub, 12, color = Muted); Gap(16) }
@Composable private fun Conditions(weather: Result<BogorWeather>?, hourlyWeather: Result<List<WeatherPeriod>>?, air: Result<AirReading>?, fuel: Result<FuelPrices>?, fuelBusy: Boolean, canRefresh: Boolean, refreshFuel: () -> Unit) {
    val data = weather?.getOrNull()
    var time by remember { mutableStateOf(java.time.LocalTime.now(TRIP_ZONE)) }
    LaunchedEffect(Unit) { while (true) { delay(10_000); time = java.time.LocalTime.now(TRIP_ZONE) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt("Kondisi", 32, true)
            val nowTime = time.format(DateTimeFormatter.ofPattern("HH:mm"))
            Txt("Paledang, Bogor Tengah · $nowTime", 12, color = Muted)
            if (data?.refreshFailed == true) Txt("Gagal memperbarui · Prakiraan sebelumnya", 11, color = Muted)
        }
        Art(R.drawable.v3_helmet, Modifier.size(47.dp).background(Pale, CircleShape))
    }
    Gap(13)
    WeatherPair(weather, air)
    Gap(15)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Txt("Prakiraan per Jam", 16, true)
        Txt("Geser ke kanan ›", 11, color = Muted)
    }
    Gap(7)
    val periods = hourlyWeather?.getOrNull()?.takeIf { it.isNotEmpty() } ?: data?.upcoming.orEmpty()
    if (periods.isEmpty()) ReferenceCard(Modifier.fillMaxWidth()) {
        Txt(if (weather == null && hourlyWeather == null) "Memuat prakiraan…" else "Prakiraan berikutnya belum tersedia.", 12, color = Muted, modifier = Modifier.padding(12.dp))
    } else LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(periods) { period ->
            Surface(
                modifier = Modifier.width(88.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, Line),
            ) {
                Column(
                    Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Txt(period.time.format(DateTimeFormatter.ofPattern("HH.mm")), 12, true)
                    WeatherGlyph(period.description, 26.dp)
                    Txt("${period.temperature}°C", 16, true)
                    Txt(period.description, 10, color = Muted, max = 2)
                }
            }
        }
    }
    Gap(14)
    val prices = fuel?.getOrNull()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt("Harga BBM Jawa Barat", 18, true)
            Txt(prices?.let { "HargaBensin.id · ${it.updated.format(priceDate)}" } ?: "HargaBensin.id", 11, color = Muted)
        }
        Art(R.drawable.v3_fuel, Modifier.size(54.dp, 40.dp))
    }
    Gap(5)
    if (prices == null) Txt(if (fuel == null) "Memuat harga…" else "Harga belum tersedia.", 12, color = Muted)
    else {
        val rupiah = NumberFormat.getIntegerInstance(indonesia)
        val colors = listOf(0xFFCDE9C5, 0xFFCFE0FA, 0xFFCAF1DA, 0xFFFFD5CF, 0xFFD8E6D6)
        ReferenceCard(Modifier.fillMaxWidth()) {
            prices.prices.sortedWith(compareBy<FuelPrice> { it.brand != "Pertamina" }.thenBy { it.rupiah }).forEachIndexed { i, price ->
                if (i != 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = Line)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.background(Color(colors[i % colors.size]), RoundedCornerShape(7.dp)).padding(horizontal = 6.dp, vertical = 3.dp)) { Txt(price.product, 12) }
                    }
                    Spacer(Modifier.width(6.dp))
                    Txt("Rp${rupiah.format(price.rupiah)}/L", 13, true)
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        IconButton(onClick = refreshFuel, enabled = canRefresh && !fuelBusy,
            modifier = Modifier.semantics { contentDescription = "Perbarui harga BBM" }) {
            if (fuelBusy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, tint = Deep)
        }
    }
}

@Composable private fun Performance(prefs: SharedPreferences, info: (String) -> Unit, location: android.location.Location?,
    selectedDate: String?, selectDate: (String?) -> Unit, onSummary: (java.time.LocalDate) -> Unit, result: FatigueResult, example: Boolean) {
    TripPerformance(prefs, info, location, selectedDate, selectDate, onSummary, result, example)
}

private fun openNotificationSettings(context: android.content.Context) {
    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
}

@Composable private fun ReminderSetting(prefs: SharedPreferences) {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(prefs.getBoolean(REMINDER_ENABLED, false)) }
    var canNotify by remember { mutableStateOf(context.canNotify()) }
    DisposableEffect(owner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val available = context.canNotify()
                if (canNotify != available) {
                    canNotify = available
                    ScheduleReminder.sync(context)
                }
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        canNotify = allowed && context.canNotify()
        ScheduleReminder.sync(context)
    }
    Column {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).background(Pale, CircleShape), contentAlignment = Alignment.Center) { NavGlyph(5, Deep) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Txt("Pengingat Kerja & Cuaca", 13, true)
                Txt(if (enabled && !canNotify) "Izinkan notifikasi di pengaturan Android." else if (enabled) "Aktif · Pengingat kerja, minum (panas), & hujan" else "Nonaktif · Pengingat kerja, minum (panas), & hujan", 11, color = Muted)
                if (enabled && !canNotify) TextButton(onClick = { openNotificationSettings(context) }) {
                    Txt("Pengaturan notifikasi", 12, true, Deep)
                }
            }
            Switch(checked = enabled, onCheckedChange = { value ->
                enabled = value
                prefs.edit().putBoolean(REMINDER_ENABLED, value).apply()
                ScheduleReminder.sync(context)
                if (value && !context.canNotify() && Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }, modifier = Modifier.semantics { contentDescription = "Pengingat sebelum kerja" })
        }
    }
    Gap(7)
}

@Composable private fun Maps(
    position: MapLocationState, requestPermission: () -> Unit, permissionDenied: Boolean,
    nearby: NearbyUiState, shown: List<PlaceDistance>, extras: PlaceExtrasStore,
    consent: Boolean, setConsent: (Boolean)->Unit, selectPlace: (PlaceDistance)->Unit,
    photoRefresh: Int, pulling: Boolean, refresh: () -> Unit, onAdd: () -> Unit,
    onReview: (() -> Unit)?, onDrafts: (() -> Unit)?, publicMarkers: List<PlaceDistance>,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Txt("Maps",27,true)
        Gap(8)
        Box(Modifier.fillMaxWidth().weight(1f).heightIn(min=200.dp).clip(RoundedCornerShape(17.dp)).background(Pale)) {
            key(attempt) {
                SahayaGoogleMap(0, { failed=false }, { failed=true }, (shown + publicMarkers).distinctBy { it.place.id }, selectPlace, Modifier.fillMaxSize(),
                    location=position.location,
                    )
            }
            if (position.location == null && publicMarkers.isEmpty() && shown.none { it.place.id.startsWith("pilot:") }) Box(Modifier.align(Alignment.Center)) { MapAccess(position, permissionDenied, requestPermission) }
            else if (failed) TextButton(onClick={attempt++; failed=false}) { Txt("Peta belum tersedia · Coba lagi",12,true) }
        }
        Gap(8)
        DataRefresh(pulling, refresh, Modifier.weight(1.2f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onAdd) { Txt("+ Tambah tempat", 13, true, Deep) }
                    onDrafts?.let { TextButton(onClick = it) { Txt("Draf", 12, true, Deep) } }
                    onReview?.let { TextButton(onClick = it) { Txt("Verifikasi", 12, true, Deep) } }
                }
                HomePlaces(nearby,shown,extras,false,consent,setConsent,selectPlace,if (nearby.restOnly) 3 else 12, photoRefresh = photoRefresh)
            }
        }
    }
}

internal fun distanceLabel(meters: Double): String {
    val number = NumberFormat.getNumberInstance(indonesia).apply {
        maximumFractionDigits = if (meters < 1000) 0 else 1
    }
    return if (meters < 1000) "${number.format(meters)} m" else "${number.format(meters / 1000)} km"
}

@Composable private fun Settings(p: ProfileDraft, prefs: SharedPreferences, edit: (Int) -> Unit, info: (String) -> Unit,
    placesConsent: Boolean, revokePlacesConsent: () -> Unit, accountUser: com.google.firebase.auth.FirebaseUser?, onAccount: (() -> Unit)?) {
    val settingsContext = LocalContext.current
    val apps = appsOptions.filterIndexed { index, _ -> p.apps and (1 shl index) != 0 }
    val workDays = days.filterIndexed { index, _ -> p.days and (1 shl index) != 0 }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    Header("Pengaturan", "Kelola profil, jadwal, dan izin aplikasi")
    ReferenceCard(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { detail = "Profil Driver" }) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Art(R.drawable.v3_helmet, Modifier.size(69.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Txt(p.name.ifBlank { "Profil Driver" }, 22, true)
                Txt(listOfNotNull(p.area, tenureOptions.getOrNull(p.tenure)).joinToString(" · "), 12, color = Muted)
            }
            NavGlyph(14, Muted)
        }
    }
    Gap(13)
    if (onAccount != null) SettingSection("Akun") {
        SettingRow(if (accountUser == null) "Masuk atau daftar" else "Atur akun",
            accountUser?.email ?: "Google atau email", 6, onAccount)
    }
    SettingSection("Profil & Kerja") {
        SettingRow("Profil Driver", "Nama panggilan & usia", 6) { detail = "Profil Driver" }
        SettingRow("Aplikasi Ojol", apps.joinToString(", ").ifBlank { "Pilih aplikasi" }, 4) { edit(3) }
        SettingRow("Jadwal & Wilayah", "${p.area} · ${workDays.joinToString(", ")} · ${p.start}–${p.end}", 7) { detail = "Jadwal & Wilayah" }
    }
    var emergencyEditor by rememberSaveable { mutableStateOf(false) }
    var emergencyContact by remember { mutableStateOf(EmergencyContactStore.read(settingsContext)) }
    SettingSection("Notifikasi & Izin") {
        ReminderSetting(prefs)
        SettingRow("Email Orang Tercinta", emergencyContact.summary, 19) { emergencyEditor = true }
        SettingRow("Izin & Privasi", "Lokasi, deteksi gerak, & data Google", 11) { detail = "Izin & Privasi" }
    }
    if (emergencyEditor) {
        EmergencyContactEditDialog(
            initial = emergencyContact,
            onSave = { saved ->
                EmergencyContactStore.save(settingsContext, saved)
                emergencyContact = saved
                emergencyEditor = false
            },
            onDismiss = { emergencyEditor = false },
        )
    }
    var homeEditor by rememberSaveable { mutableStateOf(false) }
    var devScreen by rememberSaveable { mutableStateOf(false) }
    SettingSection("Data tidur & Lokasi") {
        FatigueSleepSettings()
        SettingRow("Alamat Rumah", "Tandai untuk deteksi mulai & selesai bekerja", 3) { homeEditor = true }
    }
    SettingSection("Developer") {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) {
                DevFatigueState.open(java.time.LocalDate.now(FATIGUE_WIB))
                devScreen = true
            }.heightIn(min = 58.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).background(OnboardingMint, CircleShape), contentAlignment = Alignment.Center) {
                NavGlyph(23, Deep)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Txt("Mode Developer", 13, true)
                Txt("Bypass sensor untuk simulasi & uji coba Skor Lelah", 11, color = Muted)
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = DevFatigueState.enabled,
                onCheckedChange = { on ->
                    if (on) {
                        DevFatigueState.open(java.time.LocalDate.now(FATIGUE_WIB))
                        DevFatigueState.apply(java.time.LocalDate.now(FATIGUE_WIB))
                        devScreen = true
                    } else {
                        DevFatigueState.enabled = false
                    }
                },
                modifier = Modifier.semantics { contentDescription = "Mode Developer" },
            )
        }
    }
    if (homeEditor) androidx.compose.ui.window.Dialog(onDismissRequest={homeEditor=false}, properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), color=Fog) {
            Column {
                TextButton(onClick={ HomeLocationStore.save(settingsContext, null); homeEditor=false }) { Txt("Hapus rumah & jeda pencatatan") }
                GoogleHomeAddressScreen({homeEditor=false}, { home ->
                    val wasActive = settingsContext.getSharedPreferences("work", android.content.Context.MODE_PRIVATE).trackingAllowed()
                    HomeLocationStore.save(settingsContext, home)
                    if (home != null && wasActive) TrackingStarter.resume(settingsContext)
                    homeEditor=false
                }, editing=true)
            }
        }
    }
    if (devScreen) androidx.compose.ui.window.Dialog(onDismissRequest = { devScreen = false },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), color = Fog) {
            DevFatigueScreen { devScreen = false }
        }
    }
    FatigueQaEntry()
    detail?.let { name ->
        AlertDialog(onDismissRequest = { detail = null }, title = { Txt(name, 20, true) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                when (name) {
                    "Profil Driver" -> {
                        SettingRow("Nama panggilan", p.name.ifBlank { "Tambahkan nama" }, 6) { detail = null; edit(1) }
                        SettingRow("Usia", ageOptions.getOrNull(p.age) ?: "Belum diisi", 6) { detail = null; edit(2) }
                        SettingRow("Pengalaman", tenureOptions.getOrNull(p.tenure) ?: "Belum diisi", 7) { detail = null; edit(4) }
                    }
                    "Jadwal & Wilayah" -> {
                        SettingRow("Wilayah kerja", p.area, 3) { detail = null; edit(5) }
                        SettingRow("Hari dan jam kerja", "${workDays.joinToString(", ")} · ${p.start}–${p.end}", 7) { detail = null; edit(6) }
                    }
                    else -> {
                        TrackingPrivacyChoices(prefs)
                        SahayaPermissionPanel()
                        Txt("Rute GPS disimpan di HP. Atur penyimpanan atau hapus rute lewat Kinerja. Pencarian Google hanya mengirim titik yang dibulatkan setelah kamu setuju.", 12)
                        if (placesConsent) TextButton(onClick = revokePlacesConsent) { Txt("Cabut persetujuan pencarian Google", 12, true, Deep) }
                    }
                }
            } }, confirmButton = { TextButton(onClick = { detail = null }) { Txt("Tutup", 13, true, Deep) } })
    }
}

@Composable private fun SettingSection(title: String, rows: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Line), shadowElevation = 2.dp) {
        Column {
            Txt(title, 15, true, Deep, Modifier.padding(start = 14.dp, top = 13.dp, bottom = 3.dp))
            rows()
        }
    }
    Gap(13)
}

@Composable private fun SettingRow(label: String, desc: String, glyph: Int, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click)
            .heightIn(min = 58.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).background(OnboardingMint, CircleShape), contentAlignment = Alignment.Center) {
            NavGlyph(glyph, Deep)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Txt(label, 13, true)
            Txt(desc, 11, color = Muted)
        }
        NavGlyph(14, Muted)
    }
}

@Composable internal fun NavGlyph(id: Int, color: Color) {
    Canvas(Modifier.size(19.dp)) {
        val u = size.width / 20f
        fun point(a: Float,b: Float) = Offset(a*u,b*u)
        fun line(vararg x: Pair<Int,Int>) { val path = Path(); path.moveTo(x[0].first*u,x[0].second*u); x.drop(1).forEach { path.lineTo(it.first*u,it.second*u) }; drawPath(path,color,style=androidx.compose.ui.graphics.drawscope.Stroke(1.7f*u,cap=androidx.compose.ui.graphics.StrokeCap.Round,join=androidx.compose.ui.graphics.StrokeJoin.Round)) }
        when(id) {
            0 -> { line(1 to 9,10 to 2,19 to 9); line(4 to 8,4 to 18,8 to 18,8 to 13,12 to 13,12 to 18,16 to 18,16 to 8) }
            1 -> line(2 to 13,4 to 9,7 to 9,8 to 5,12 to 4,15 to 7,16 to 9,19 to 10,19 to 14,16 to 16,4 to 16,2 to 13)
            2 -> { line(2 to 18,18 to 18); line(4 to 15,4 to 9); line(10 to 15,10 to 3); line(16 to 15,16 to 7) }
            3 -> { line(10 to 19,4 to 11,4 to 6,7 to 2,13 to 2,16 to 6,16 to 11,10 to 19); drawCircle(color,2*u,point(10f,8f)) }
            4 -> for (a in listOf(3f, 12f)) for (b in listOf(3f, 12f)) drawRoundRect(color, topLeft = point(a,b), size = androidx.compose.ui.geometry.Size(5*u, 5*u), cornerRadius = androidx.compose.ui.geometry.CornerRadius(u))
            5 -> { line(3 to 15,5 to 13,5 to 8,7 to 5,13 to 5,15 to 8,15 to 13,17 to 15,3 to 15); line(8 to 18,12 to 18); line(10 to 3,10 to 5) }
            10 -> { line(8 to 2,12 to 2,13 to 5,16 to 5,18 to 8,16 to 10,18 to 13,16 to 16,13 to 16,12 to 18,8 to 18,7 to 16,4 to 16,2 to 13,4 to 10,2 to 8,4 to 5,7 to 5,8 to 2); drawCircle(color,3*u,point(10f,10f),style=androidx.compose.ui.graphics.drawscope.Stroke(1.5f*u)) }
            11 -> { line(10 to 2,17 to 5,16 to 12,14 to 15,10 to 18,6 to 15,4 to 12,3 to 5,10 to 2); drawCircle(color,2*u,point(10f,9f)) }
            12 -> { line(2 to 8,7 to 8,14 to 4,14 to 16,7 to 12,2 to 12,2 to 8); line(5 to 12,7 to 17); line(17 to 8,19 to 7); line(17 to 12,19 to 13) }
            13 -> { line(2 to 10,2 to 8,5 to 6,7 to 3,11 to 3,14 to 6,17 to 6,19 to 9,17 to 11,3 to 11,2 to 10); line(6 to 14,5 to 17); line(11 to 14,10 to 17); line(16 to 14,15 to 17) }
            16 -> { val shell=Path().apply { moveTo(3*u,16*u); quadraticTo(0*u,10*u,4*u,5*u); quadraticTo(9*u,0*u,15*u,5*u); quadraticTo(19*u,8*u,19*u,17*u); quadraticTo(12*u,19*u,3*u,16*u); close() }; drawPath(shell,color); val visor=Path().apply { moveTo(18*u,7*u); quadraticTo(9*u,8*u,9*u,10*u); quadraticTo(11*u,14*u,19*u,14*u) }; drawPath(visor,Color.White,style=androidx.compose.ui.graphics.drawscope.Stroke(1.1f*u)); drawCircle(Color.White,0.65f*u,point(6.5f,10f)) }
            17 -> {
                val star = Path().apply {
                    moveTo(10*u, 1*u); lineTo(12.8f*u, 6.8f*u); lineTo(19*u, 7.6f*u)
                    lineTo(14.5f*u, 12*u); lineTo(15.6f*u, 18.3f*u); lineTo(10*u, 15.3f*u)
                    lineTo(4.4f*u, 18.3f*u); lineTo(5.5f*u, 12*u); lineTo(1*u, 7.6f*u)
                    lineTo(7.2f*u, 6.8f*u); close()
                }
                drawPath(star, color)
            }
            18 -> {
                val bolt = Path().apply {
                    moveTo(11.5f * u, 1.5f * u); lineTo(4.5f * u, 11f * u); lineTo(9.8f * u, 11f * u)
                    lineTo(8.5f * u, 18.5f * u); lineTo(15.5f * u, 9f * u); lineTo(10.2f * u, 9f * u); close()
                }
                drawPath(bolt, color)
            }
            19 -> {
                val heart = Path().apply {
                    moveTo(10f * u, 17.5f * u)
                    cubicTo(3f * u, 13f * u, 2f * u, 8.5f * u, 4.5f * u, 5.5f * u)
                    cubicTo(6.5f * u, 3.3f * u, 9f * u, 4.5f * u, 10f * u, 6.5f * u)
                    cubicTo(11f * u, 4.5f * u, 13.5f * u, 3.3f * u, 15.5f * u, 5.5f * u)
                    cubicTo(18f * u, 8.5f * u, 17f * u, 13f * u, 10f * u, 17.5f * u); close()
                }
                drawPath(heart, color)
            }
            20 -> {
                drawCircle(color, 2.7f * u, point(5f, 15f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.6f * u))
                drawCircle(color, 2.7f * u, point(15.5f, 15f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.6f * u))
                line(5 to 15, 9 to 11, 13 to 11, 15 to 15); line(11 to 7, 14 to 7, 15 to 11); line(7 to 11, 9 to 8)
            }
            21 -> {
                val moon = Path().apply {
                    moveTo(13.5f * u, 3.2f * u)
                    cubicTo(7.5f * u, 4f * u, 4.5f * u, 10.5f * u, 8.5f * u, 15.2f * u)
                    cubicTo(11.5f * u, 18f * u, 15.8f * u, 17.2f * u, 17.2f * u, 14.5f * u)
                    cubicTo(13.5f * u, 15.2f * u, 10.5f * u, 12.2f * u, 11.2f * u, 8.2f * u)
                    cubicTo(11.5f * u, 6.2f * u, 12.4f * u, 4.5f * u, 13.5f * u, 3.2f * u); close()
                }
                drawPath(moon, color)
            }
            22 -> line(13 to 4, 7 to 10, 13 to 16)
            23 -> { line(7 to 6, 3 to 10, 7 to 14); line(13 to 6, 17 to 10, 13 to 14); line(11 to 5, 9 to 15) }
            15 -> line(5 to 8,10 to 13,15 to 8)
            14 -> line(8 to 5,13 to 10,8 to 15)
            6 -> { drawCircle(color,3*u,point(10f,6f),style=androidx.compose.ui.graphics.drawscope.Stroke(1.5f*u)); line(4 to 17,4 to 14,7 to 11,13 to 11,16 to 14,16 to 17) }
            7 -> { drawCircle(color,8*u,point(10f,10f),style=androidx.compose.ui.graphics.drawscope.Stroke(1.5f*u)); line(10 to 5,10 to 10,14 to 12) }
            8 -> { line(4 to 2,4 to 8,7 to 10,10 to 8,10 to 2); line(7 to 2,7 to 18)
                line(16 to 2,14 to 5,14 to 11,17 to 11); line(17 to 2,17 to 18) }
            9 -> { line(3 to 8,5 to 3,15 to 3,17 to 8,3 to 8)
                line(5 to 8,5 to 17,15 to 17,15 to 8); line(9 to 17,9 to 11,12 to 11,12 to 17) }
            else -> { line(3 to 4,17 to 4,17 to 16,3 to 16,3 to 4); line(6 to 8,14 to 8); line(6 to 12,13 to 12) }
        }
    }
}
