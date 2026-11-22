package id.sahaya.app

import android.Manifest
import android.os.Build
import androidx.core.content.ContextCompat
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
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
    Step("Izin lokasi", "Lokasi hanya untuk posisimu sendiri.", R.drawable.v3_privacy)
)

class MainActivity : ComponentActivity() {
    private var reminderOpen by mutableIntStateOf(0)
    override fun onResume() {
        super.onResume()
        ReminderEvents.setForeground(this, true)
    }
    override fun onStop() {
        ReminderEvents.setForeground(this, false)
        super.onStop()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (ReminderEvents.handleTap(this, intent)) reminderOpen++
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(0xFFF4F7F4.toInt(), 0xFFF4F7F4.toInt()), navigationBarStyle = SystemBarStyle.light(0xFFFFFFFF.toInt(), 0xFFF4F7F4.toInt()))
        val prefs = getSharedPreferences("work", MODE_PRIVATE)
        ScheduleReminder.sync(this)
        if (ReminderEvents.handleTap(this, intent)) reminderOpen++
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Leaf, onPrimary = Ink, surface = Color.White, background = Fog, onSurface = Ink, secondaryContainer = Mint)) {
            Surface(color = Fog, modifier = Modifier.fillMaxSize()) { Sahaya(prefs, reminderOpen) }
        } }
    }
}

internal fun SharedPreferences.profile() = ProfileDraft(
    name = getString("name", "").orEmpty(), age = getInt("age", -1), apps = getInt("apps", 0),
    tenure = getInt("tenure", -1), area = getString("area", "Kota Bogor").orEmpty(),
    days = getString("days", "1,2,3,4,5").orEmpty().split(',').mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 1..7 } }
        .fold(0) { mask, n -> mask or (1 shl (n - 1)) }.takeIf { it > 0 } ?: 31,
    start = getString("start", "07:00").orEmpty(), end = getString("end", "17:00").orEmpty()
)
private fun SharedPreferences.save(p: ProfileDraft) {
    edit().putString("name", p.name.trim()).putInt("age", p.age).putInt("apps", p.apps).putInt("tenure", p.tenure)
        .putString("area", p.area.trim()).putString("days", (1..7).filter { p.days and (1 shl (it - 1)) != 0 }.joinToString(","))
        .putString("start", p.start).putString("end", p.end).putBoolean("onboarded_v3", true).apply()
}

@Composable private fun Sahaya(prefs: SharedPreferences, reminderOpen: Int) {
    val context = LocalContext.current
    var profile by remember { mutableStateOf(prefs.profile()) }
    var draft by rememberSaveable(stateSaver = listSaver<ProfileDraft, Any>(
        save = { listOf(it.name, it.age, it.apps, it.tenure, it.area, it.days, it.start, it.end) },
        restore = { ProfileDraft(it[0] as String, it[1] as Int, it[2] as Int, it[3] as Int, it[4] as String, it[5] as Int, it[6] as String, it[7] as String) }
    )) { mutableStateOf(profile) }
    var stage by rememberSaveable { mutableIntStateOf(if (prefs.getBoolean("onboarded_v3", false)) -1 else 0) }
    var splash by rememberSaveable { mutableStateOf(true) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editor by rememberSaveable { mutableIntStateOf(-1) }
    var areaEdit by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(reminderOpen) { if (reminderOpen > 0) { tab = 0; editor = -1 } }
    val finish = { prefs.save(draft); ScheduleReminder.sync(context); profile = prefs.profile(); stage = -1; editor = -1; areaEdit = false }
    LaunchedEffect(Unit) { if (splash) { delay(650); splash = false } }
    BackHandler(!splash && (stage > 0 || editor >= 0 || tab != 0)) {
        if (editor >= 0) { editor = -1; draft = profile; areaEdit = false }
        else if (stage > 0) { stage--; areaEdit = false }
        else tab = 0
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        when {
            splash -> Splash()
            stage >= 0 || editor >= 0 -> {
                val i = if (editor >= 0) editor else stage
                key(i, editor >= 0) {
                    Onboarding(i, draft, { draft = it }, areaEdit, { areaEdit = it }, editor >= 0,
                        onBack = { if (editor >= 0) { editor = -1; draft = profile } else if (stage > 0) stage--; areaEdit = false },
                        onNext = {
                            when {
                                i == 7 -> notice = "Peta bisa dibuka tanpa izin lokasi. Untuk menampilkan posisimu, gunakan tombol Lokasi saya di Beranda atau Maps."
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
                onInfo = { notice = it })
        }
    }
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
@Composable private fun Plate(modifier: Modifier = Modifier, fill: Color = Color.White, content: @Composable ColumnScope.() -> Unit) {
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
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 99.dp)) { Chip("Kota Bogor") }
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
                        Field(p.start, { put(p.copy(start = it.take(5))) }, "Mulai (JJ:MM)", Modifier.weight(1f)); Field(p.end, { put(p.copy(end = it.take(5))) }, "Selesai (JJ:MM)", Modifier.weight(1f))
                    }
                    if (!p.canAdvance(6)) { Gap(7); Txt("Pilih hari dan jam yang berbeda dalam format JJ:MM.", 12, color = Muted) }
                }
                7 -> Plate(Modifier.fillMaxWidth()) { Column(Modifier.padding(15.dp)) { Txt("Posisimu tidak tampil ke driver lain.", 13, true); Gap(7); Txt("Izin diminta saat kamu mengetuk Lokasi saya di Beranda atau Maps.", 12, color = Muted) } }
            }
            Gap(12)
        }
        Gap(6)
        Button(onClick = onNext, enabled = p.canAdvance(i), modifier = Modifier.fillMaxWidth().heightIn(min = 49.dp), shape = RoundedCornerShape(14.dp)) {
            Txt(when { editing -> "Simpan"; i == 0 -> "Kenalan dulu"; i == 7 -> "Atur izin"; else -> "Lanjut" }, 14, true, if (p.canAdvance(i)) Ink else Muted)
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

@Composable private fun Dashboard(p: ProfileDraft, tab: Int, navigate: (Int) -> Unit, prefs: SharedPreferences, reminderOpen: Int, edit: (Int) -> Unit, onInfo: (String) -> Unit) {
    val context = LocalContext.current
    val extras = rememberPlaceExtras()
    val sim by DevSimulation.state.collectAsState()
    var dev by rememberSaveable { mutableStateOf(false) }
    var contribution by remember { mutableStateOf<Triple<Double, Double, Boolean>?>(null) }
    LaunchedEffect(reminderOpen) { if (reminderOpen > 0) dev = false }
    var locationRequest by rememberSaveable { mutableIntStateOf(1) }
    var permissionDenied by remember { mutableStateOf(false) }
    val position = rememberMapLocation(if (tab == 0 || tab == 3) locationRequest else 0)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        permissionDenied = result.values.none { it }
        if (!permissionDenied) locationRequest++
    }
    val locate: () -> Unit = {
        permissionDenied = false
        if (context.hasMapLocationPermission()) locationRequest++
        else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    val places by produceState<Result<List<BogorPlace>>?>(null, context) {
        value = conditionsResult { loadBogorPlaces(context) }
    }
    var mapCategory by rememberSaveable { mutableStateOf(PlaceCategory.Food) }
    var refresh by remember { mutableIntStateOf(0) }
    val weather by produceState<Result<BogorWeather>?>(null, refresh) {
        value = null
        value = conditionsResult { loadBogorWeather() }
    }
    val air by produceState<Result<AirReading>?>(null, refresh) {
        value = null
        value = conditionsResult { loadAirReading() }
    }
    val fuel by produceState<Result<FuelPrices>?>(null, refresh) {
        value = null
        value = conditionsResult { loadWestJavaFuelPrices() }
    }
    Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().fillMaxHeight()) {
        key(tab) {
            Column(Modifier.fillMaxWidth().weight(1f).then(if (tab == 3) Modifier else Modifier.verticalScroll(rememberScrollState())).padding(horizontal = 20.dp)) {
                Gap(10)
                when (tab) {
                    0 -> Home(p, navigate, weather, air, position, locationRequest, locate, permissionDenied, places) {
                        mapCategory = it
                        navigate(3)
                    }
                    1 -> Conditions(weather, air, fuel) { refresh++ }
                    2 -> Performance(prefs, onInfo)
                    3 -> Maps(position, locationRequest, locate, permissionDenied, places, mapCategory, extras, sim) { mapCategory = it }
                    4 -> Settings(p, prefs, edit, onInfo) { dev = true }
                }
                Gap(12)
            }
        }
        ReminderStrip { lat, lon, simulated -> contribution = Triple(lat, lon, simulated) }
        HorizontalDivider(color = Line)
        Row(Modifier.fillMaxWidth().background(Color.White), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { j, label ->
                Column(Modifier.weight(1f).heightIn(min = 55.dp).selectable(tab == j, role = Role.Tab, onClick = { navigate(j) }).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.width(42.dp).height(23.dp).background(if (tab == j) Mint else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) { NavGlyph(j, if (tab == j) Ink else Muted) }
                    Txt(label, if (j == tabs.lastIndex) 9 else 10, tab == j, max = 1)
                }
            }
        }
    }
    if (dev) DevTools { dev = false }
    contribution?.let { (lat, lon, simulated) ->
        PlaceContributionDialog(extras, null, lat, lon, simulated) { contribution = null }
    }
}

@Composable private fun Home(
    p: ProfileDraft, nav: (Int) -> Unit, weather: Result<BogorWeather>?, air: Result<AirReading>?,
    position: MapLocationState, locateRequest: Int, locate: () -> Unit, permissionDenied: Boolean,
    places: Result<List<BogorPlace>>?, showCategory: (PlaceCategory) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Txt(p.name.takeIf { it.isNotBlank() }?.let { "Halo, $it" } ?: "Selamat datang",
            29, true, modifier = Modifier.weight(1f), max = 2)
        Art(R.drawable.v3_helmet, Modifier.size(50.dp))
    }
    Gap(15)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple("Tempat terdekat", R.drawable.v3_rest, 3), Triple("Cek BBM", R.drawable.v3_fuel, 1), Triple("Jam kerja", R.drawable.v3_clock, 2)).forEach { (label, art, go) ->
            Plate(Modifier.weight(1f).clip(RoundedCornerShape(17.dp)).clickable(role = Role.Button) { nav(go) }) {
                Column(Modifier.fillMaxWidth().heightIn(min = 84.dp).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Art(art, Modifier.size(50.dp, 46.dp)); Txt(label, 11, true)
                }
            }
        }
    }
    Gap(14); WeatherPair(weather, air); Gap(14)
    var mapFailed by remember { mutableStateOf(false) }
    var mapLoading by remember { mutableStateOf(true) }
    var mapAttempt by remember { mutableIntStateOf(0) }
    val location = position.location
    LaunchedEffect(location != null) {
        if (location == null) {
            mapLoading = true
            mapFailed = false
        }
    }
    LaunchedEffect(location != null, mapAttempt, mapLoading) {
        if (location != null && mapLoading) {
            delay(25_000)
            mapLoading = false
            mapFailed = true
        }
    }
    Plate(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Txt("Lokasi kamu", 14, true)
            if (location == null) {
                LocationControls(position, permissionDenied, locate)
            } else {
                Gap(8)
                Box(Modifier.fillMaxWidth().height(176.dp).clip(RoundedCornerShape(14.dp)).background(Pale)) {
                    key(mapAttempt) {
                        BogorMap(0, onLoaded = { mapLoading = false; mapFailed = false },
                            onError = { mapLoading = false; mapFailed = true },
                            places = emptyList(), onPlaceClick = {}, modifier = Modifier.fillMaxSize(),
                            location = location, locateRequest = locateRequest, preview = true)
                    }
                    if (mapLoading) CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), color = Deep)
                    if (mapFailed) TextButton(onClick = { mapFailed = false; mapLoading = true; mapAttempt++ },
                        modifier = Modifier.align(Alignment.Center)) { Txt("Muat ulang peta", 12, true, Deep) }
                }
                TextButton(onClick = { nav(3) }) { Txt("Buka peta", 12, true, Deep) }
            }
        }
    }
    if (places?.isSuccess == true) {
        val data = places.getOrNull().orEmpty()
        Gap(14)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Art(R.drawable.v3_rest, Modifier.size(60.dp, 52.dp))
            Spacer(Modifier.width(8.dp))
            Txt(if (location == null) "Tempat sekitar pusat Bogor" else "Tempat di sekitarmu",
                17, true, modifier = Modifier.weight(1f))
        }
        Gap(8)
        val sections = remember(data, location) {
            listOf(PlaceCategory.Food, PlaceCategory.Shop).associateWith {
                nearbyPlaces(data, it, location?.latitude ?: BOGOR_LAT, location?.longitude ?: BOGOR_LON).places.take(2)
            }
        }
        sections.forEach { (category, results) ->
            if (results.isNotEmpty()) {
                Plate(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).clickable(role = Role.Button) { showCategory(category) }) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(32.dp).background(Pale, CircleShape), contentAlignment = Alignment.Center) {
                                NavGlyph(if (category == PlaceCategory.Food) 8 else 9, Deep)
                            }
                            Spacer(Modifier.width(8.dp))
                            Txt(category.label, 13, true, modifier = Modifier.weight(1f))
                            Txt("›", 20, true, Deep)
                        }
                        results.forEach { result ->
                            Gap(6)
                            Txt(result.place.name, 13)
                            Txt(distanceLabel(result.meters), 11, color = Muted)
                        }
                    }
                }
                Gap(6)
            }
        }
        if (sections.values.all { it.isEmpty() }) Txt("Belum ada tempat terdata dalam 5 km.", 12, color = Muted)
    }
}

@Composable private fun LocationControls(position: MapLocationState, denied: Boolean, locate: () -> Unit, showButton: Boolean = true) {
    val context = LocalContext.current
    Txt(if (denied) "Izin lokasi ditolak." else position.message, 11, color = Muted)
    if (showButton) TextButton(onClick = locate) { Txt("Lokasi saya", 12, true, Deep) }
    if (denied || position.gpsDisabled) TextButton(onClick = {
        context.startActivity(if (denied) Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            else Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    }) { Txt(if (denied) "Pengaturan izin aplikasi" else "Pengaturan lokasi", 12, true, Deep) }
}

private suspend fun <T> conditionsResult(load: suspend () -> T): Result<T> = try {
    Result.success(load())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}

private val indonesia = Locale.forLanguageTag("id-ID")
private val forecastTime = DateTimeFormatter.ofPattern("d MMM, HH:mm", indonesia)
private val priceDate = DateTimeFormatter.ofPattern("d MMMM uuuu", indonesia)

@Composable private fun WeatherPair(weather: Result<BogorWeather>?, air: Result<AirReading>?) {
    val period = weather?.getOrNull()?.selected
    val reading = air?.getOrNull()
    val band = reading?.let { pm25Band(it.pm25) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Plate(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.fillMaxHeight().padding(11.dp)) {
                ConditionsCardTitle("Cuaca", R.drawable.v3_weather)
                Gap(6)
                if (period != null) {
                    Txt("${period.temperature}°C", 22, true)
                    Txt(period.description, 11, true)
                    Spacer(Modifier.weight(1f))
                    Gap(6)
                    Txt("Paledang · BMKG", 10, color = Muted)
                    Txt("${period.time.format(forecastTime)} WIB", 10, color = Muted)
                } else Txt(if (weather == null) "Memuat…" else "Data belum tersedia", 11, true)
            }
        }
        Plate(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.fillMaxHeight().padding(11.dp)) {
                ConditionsCardTitle("Kualitas udara", R.drawable.v3_air)
                Gap(6)
                if (reading != null && band != null) {
                    val value = NumberFormat.getNumberInstance(indonesia).format(reading.pm25)
                    Txt(value, 22, true)
                    Txt("PM2.5 · µg/m³", 10, color = Muted)
                    Gap(4)
                    val statusColor = when (band.status) {
                        "Bersih" -> Deep
                        "Waspada" -> Color(0xFF835000)
                        else -> Color(0xFF9A2D22)
                    }
                    Txt(band.status, 12, true, statusColor)
                } else Txt(if (air == null) "Memuat…" else "Data belum tersedia", 11, true)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showGuide = true }, contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)) {
                    Txt("Panduan", 12, true, Deep)
                }
            }
        }
    }
    if (showGuide) AlertDialog(
        onDismissRequest = { showGuide = false },
        title = { Txt("Panduan kualitas udara", 19, true) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (reading != null && band != null) {
                    Txt("${band.status} · ${band.category}", 13, true)
                    Txt("BMKG Cibeureum, Kabupaten Bogor", 11, color = Muted)
                    Txt(reading.measuredAt.format(forecastTime), 11, color = Muted)
                    Gap(12)
                }
                Txt("Rentang PM2.5 dalam µg/m³", 12, true)
                Pm25Band.entries.forEach { level ->
                    Gap(8)
                    Txt("${level.range} · ${level.category}", 12, true)
                    Txt(level.advice, 11, color = Muted)
                }
            }
        },
        confirmButton = { TextButton(onClick = { showGuide = false }) { Txt("Tutup", 13, true, Deep) } }
    )
}

@Composable private fun ConditionsCardTitle(title: String, art: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Txt(title, 12, true, modifier = Modifier.weight(1f))
        Art(art, Modifier.size(30.dp))
    }
}

@Composable private fun Header(title: String, sub: String) { Txt(title, 30, true); Gap(4); Txt(sub, 12, color = Muted); Gap(16) }
@Composable private fun Conditions(weather: Result<BogorWeather>?, air: Result<AirReading>?, fuel: Result<FuelPrices>?, refresh: () -> Unit) {
    Header("Kondisi", "Prakiraan BMKG untuk Paledang, Bogor Tengah")
    WeatherPair(weather, air)
    Gap(6)
    val loaded = weather != null && air != null && fuel != null
    TextButton(onClick = refresh, enabled = loaded) {
        Txt("Perbarui data", 12, true, if (loaded) Deep else Muted)
    }
    Gap(8)
    Txt("Prakiraan berikutnya · Tiap 3 jam", 17, true); Gap(9)
    val periods = weather?.getOrNull()?.upcoming.orEmpty()
    if (periods.isEmpty()) Txt(if (weather == null) "Memuat prakiraan…" else "Prakiraan berikutnya belum tersedia.", 12, color = Muted)
    else Plate(Modifier.fillMaxWidth()) {
        periods.forEach { period ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Txt("${period.time.format(forecastTime)} WIB", 12)
                    Txt(period.description, 11, color = Muted)
                }
                Txt("${period.temperature}°C", 13, true)
            }
        }
    }
    Gap(18)
    Txt("Harga BBM Jawa Barat", 17, true); Gap(6)
    val prices = fuel?.getOrNull()
    if (prices == null) {
        Txt(if (fuel == null) "Memuat harga…" else "Harga belum tersedia. Coba perbarui data.", 12, color = Muted)
    } else {
        Txt("HargaBensin.id · ${prices.updated.format(priceDate)}", 11, color = Muted)
        Gap(9)
        val rupiah = NumberFormat.getIntegerInstance(indonesia)
        Plate(Modifier.fillMaxWidth()) {
            prices.prices.forEach { price ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Art(R.drawable.v3_fuel, Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(price.product, 12, true)
                        Txt(price.brand, 10, color = Muted)
                    }
                    Spacer(Modifier.width(8.dp))
                    Txt("Rp${rupiah.format(price.rupiah)}/L", 12, true)
                }
            }
        }
    }
}

@Composable private fun Performance(prefs: SharedPreferences, info: (String) -> Unit) {
    val context = LocalContext.current
    val tracking by DriveTracking.status.collectAsState()
    val active = tracking == TrackingStatus.Waiting || tracking == TrackingStatus.Ready
    var historyChange by remember { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key?.startsWith("movement_") == true) historyChange++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val history = remember(prefs, historyChange) {
        prefs.all.mapNotNull { (key, value) ->
            if (!key.startsWith("movement_") || value !is Long || value <= 0) null
            else runCatching { java.time.LocalDate.parse(key.removePrefix("movement_")) to value }.getOrNull()
        }.sortedByDescending { it.first }
    }
    val service = Intent(context, DriveTracking::class.java)
    val start = {
        try {
            ContextCompat.startForegroundService(context, service)
        } catch (_: SecurityException) {
            info("Aktifkan izin lokasi presisi untuk mencatat perjalanan.")
        } catch (_: IllegalStateException) {
            info("Buka layar Kinerja lalu coba aktifkan pencatatan lagi.")
        }
        Unit
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) start()
        else info("Pencatatan perjalanan memerlukan izin lokasi presisi.")
    }
    val requestLocation = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) start()
        else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed && context.canNotify()) requestLocation()
        else info("Aktifkan notifikasi Sahaya di pengaturan Android agar status pencatatan terlihat.")
    }
    Header("Kinerja", "Perkiraan waktu bergerak pada jadwal kerja")
    Plate(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Txt(tracking.label, 14, true)
            Gap(6)
            Txt("GPS mencatat perkiraan waktu bergerak. Durasi order, waktu menunggu, dan rehat tidak diukur.", 12, color = Muted)
            Gap(6)
            if (active) TextButton(onClick = { context.stopService(service) }) { Txt("Hentikan pencatatan", 13, true, Deep) }
            else TextButton(onClick = {
                if (context.canNotify()) requestLocation()
                else if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else openNotificationSettings(context)
            }) { Txt("Aktifkan pencatatan otomatis", 13, true, Deep) }
        }
    }
    Gap(18)
    Txt("Riwayat perjalanan", 17, true)
    Gap(8)
    if (history.isEmpty()) Txt("Riwayat akan terisi setelah perjalanan pertama tercatat.", 12, color = Muted)
    else history.take(30).forEach { (date, duration) ->
        val minutes = duration / 60_000
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Txt(date.format(priceDate), 13)
            Txt(if (minutes == 0L) "< 1 mnt" else "${minutes / 60} jam ${minutes % 60} mnt", 13, true)
        }
        HorizontalDivider(color = Line)
    }
    val legacyDuration = prefs.getLong("lastWork", -1L)
    if (legacyDuration >= 0L) {
        Gap(14)
        Txt("Catatan kerja sebelumnya · ${legacyDuration / 60_000} menit", 12, color = Muted)
    }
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
    Plate(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt("Pengingat jadwal kerja", 13, true)
                Txt(if (enabled && !canNotify) "Izinkan notifikasi di pengaturan Android." else "Notifikasi saat jadwal kerja dimulai.", 11, color = Muted)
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
            }, modifier = Modifier.semantics { contentDescription = "Pengingat jadwal kerja" })
        }
    }
    Gap(7)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Maps(
    position: MapLocationState, locationRequest: Int, locate: () -> Unit, permissionDenied: Boolean,
    places: Result<List<BogorPlace>>?, category: PlaceCategory, extras: PlaceExtrasStore, sim: SimulationState, selectCategory: (PlaceCategory) -> Unit
) {
    var selected by remember { mutableStateOf<PlaceDistance?>(null) }
    var showPlaceSources by remember { mutableStateOf(false) }
    var editingPlace by remember { mutableStateOf<BogorPlace?>(null) }
    var cheapest by rememberSaveable { mutableStateOf(false) }
    val location = position.location.takeUnless { sim.enabled }
    val candidates = (if (sim.enabled) emptyList() else places?.getOrNull().orEmpty()) + extras.contributedPlaces(sim.enabled).filter { !sim.enabled || it.id.startsWith("demo:") }
    val order = if (cheapest) compareBy<PlaceDistance> { extras.recordFor(it.place)?.price?.min ?: Long.MAX_VALUE }
        .thenBy { extras.recordFor(it.place)?.price?.max ?: Long.MAX_VALUE }.thenBy { it.meters } else null
    val nearby = nearbyPlaces(candidates, category,
        if (sim.enabled) sim.latitude else location?.latitude ?: BOGOR_LAT,
        if (sim.enabled) sim.longitude else location?.longitude ?: BOGOR_LON, order)
    var attempt by remember { mutableIntStateOf(0) }
    var resetRequest by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(attempt, loading) {
        if (loading) { delay(25_000); if (loading) { failed = true; loading = false } }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Txt("Maps", 27, true); Chip(if (sim.enabled) "Kota Bogor · Simulasi" else "Kota Bogor")
        }
        Gap(10)
        Box(Modifier.fillMaxWidth().weight(1.4f).clip(RoundedCornerShape(17.dp)).background(Pale)) {
            key(attempt) {
                BogorMap(resetRequest, modifier = Modifier.fillMaxSize(),
                    places = nearby.places, onPlaceClick = { selected = it },
                    simulatedPosition = if (sim.enabled) sim.latitude to sim.longitude else null,
                    location = location, locateRequest = locationRequest,
                    onLoaded = { loading = false; failed = false },
                    onError = { loading = false; failed = true })
            }
            if (loading || failed) Plate(Modifier.align(Alignment.TopCenter).padding(12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    if (loading) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = Deep, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp)); Txt("Memuat peta…", 13)
                        }
                    } else {
                        Txt("Peta belum bisa dimuat.", 14, true)
                        Txt("Periksa koneksi internet, lalu coba lagi.", 12, color = Muted)
                        TextButton(onClick = { failed = false; loading = true; attempt++ }) { Txt("Coba lagi", 13, true, Deep) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = locate, enabled = !sim.enabled, modifier = Modifier.weight(1f)) { Txt("Lokasi saya", 13, true, Deep) }
            TextButton(onClick = { resetRequest++ }, modifier = Modifier.weight(1f)) { Txt("Kota Bogor", 13, true, Deep) }
        }
        if (!sim.enabled) LocationControls(position, permissionDenied, locate, showButton = false)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaceCategory.entries.forEach { type ->
                FilterChip(selected = category == type, onClick = { selectCategory(type) },
                    label = { Txt(type.label, 12, true) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Mint))
            }
            FilterChip(selected = cheapest, onClick = { cheapest = !cheapest }, label = { Txt("Termurah", 12, true) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Mint))
        }
        Txt("${if (sim.enabled) "Dekat driver simulasi" else if (location == null) "Sekitar pusat Bogor" else "Dekat posisi driver"} · ${nearby.radiusKm} km", 12, true)
        Gap(4)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (nearby.places.isEmpty()) item {
                Txt(when {
                    places == null -> "Memuat daftar tempat…"
                    places.isFailure -> "Daftar tempat belum bisa dibuka."
                    else -> "Belum ada ${category.label.lowercase()} terdata dalam ${nearby.radiusKm} km."
                }, 12, color = Muted)
            }
            items(nearby.places, key = { it.place.id }) { result ->
                Plate(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).clickable(role = Role.Button) {
                    selected = result
                }) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Txt(result.place.name, 13, true)
                        Txt(distanceLabel(result.meters), 11, color = Muted)
                        Txt(priceLabel(extras, result.place), 11, true, Deep)
                    }
                }
            }
        }
        Gap(4)
        Txt("Data tempat · Overture Maps dan © OpenStreetMap", 10, color = Muted,
            modifier = Modifier.clickable(role = Role.Button) { selected = null; showPlaceSources = true })
    }
    if (showPlaceSources) AlertDialog(onDismissRequest = { showPlaceSources = false },
        title = { Txt("Sumber data tempat", 18, true) },
        text = { Txt("Overture Maps Foundation · ODbL 1.0 untuk basis data gabungan dengan © OpenStreetMap contributors. Rincian sumber, tanggal ekstraksi, dan lisensi tersedia di dokumentasi Sahaya.", 13) },
        confirmButton = { TextButton(onClick = { showPlaceSources = false }) { Txt("Tutup", 13, true) } })
    selected?.let { result ->
        PlaceDetailsDialog(result, extras, location, { selected = null }) {
            selected = null
            editingPlace = result.place
        }
    }
    editingPlace?.let { place ->
        PlaceContributionDialog(extras, place, place.latitude, place.longitude, sim.enabled) { editingPlace = null }
    }
}

private fun distanceLabel(meters: Double): String {
    val number = NumberFormat.getNumberInstance(indonesia).apply {
        maximumFractionDigits = if (meters < 1000) 0 else 1
    }
    val distance = if (meters < 1000) "${number.format(meters)} m" else "${number.format(meters / 1000)} km"
    return "Jarak perkiraan $distance"
}

@Composable private fun Settings(p: ProfileDraft, prefs: SharedPreferences, edit: (Int) -> Unit, info: (String) -> Unit, openDev: () -> Unit) {
    val context = LocalContext.current
    val apps = appsOptions.filterIndexed { index, _ -> p.apps and (1 shl index) != 0 }
    val workDays = days.filterIndexed { index, _ -> p.days and (1 shl index) != 0 }
    Header("Pengaturan", "Kelola profil, jadwal, dan izin aplikasi")
    if (DevSimulation.isAvailable(context)) {
        SettingSection("Uji aplikasi") {
            SettingRow("Mode Dev", "Joystick, percepat waktu, dan uji notifikasi", 7, openDev)
        }
    }

    SettingSection("Profil driver") {
        SettingRow("Nama panggilan", p.name.ifBlank { "Tambahkan nama" }, 6) { edit(1) }
        HorizontalDivider(color = Line)
        SettingRow("Usia", ageOptions.getOrNull(p.age) ?: "Opsional", 6) { edit(2) }
        HorizontalDivider(color = Line)
        SettingRow("Aplikasi ojol", apps.joinToString(", ").ifBlank { "Pilih aplikasi" }, 4) { edit(3) }
        HorizontalDivider(color = Line)
        SettingRow("Pengalaman", tenureOptions.getOrNull(p.tenure) ?: "Pilih lama pengalaman", 7) { edit(4) }
    }

    SettingSection("Jadwal dan wilayah") {
        SettingRow("Wilayah kerja", p.area, 3) { edit(5) }
        HorizontalDivider(color = Line)
        SettingRow("Hari dan jam kerja", "${workDays.joinToString(", ")} · ${p.start}–${p.end}", 7) { edit(6) }
    }

    Txt("Notifikasi", 15, true)
    Gap(8)
    ReminderSetting(prefs)
    Gap(14)

    SettingSection("Izin dan privasi") {
        SettingRow("Izin lokasi", "Kelola akses lokasi di Android", 3) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")))
        }
        HorizontalDivider(color = Line)
        SettingRow("Penggunaan data lokasi", "Peta, petunjuk jalan, dan waktu bergerak", 6) {
            info("Beranda dan Maps memakai posisi perangkat selama layar terbuka. Jika kamu mengaktifkan pencatatan di Kinerja, Sahaya membaca GPS di latar belakang dengan notifikasi aktif. Hanya durasi bergerak yang disimpan di perangkat. Saat membuka petunjuk jalan via web, koordinat awal dipakai untuk membuat rute.")
        }
    }
}

@Composable private fun SettingSection(title: String, rows: @Composable ColumnScope.() -> Unit) {
    Txt(title, 15, true)
    Gap(8)
    Plate(Modifier.fillMaxWidth(), content = rows)
    Gap(18)
}

@Composable private fun SettingRow(label: String, desc: String, glyph: Int, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click)
            .heightIn(min = 58.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(34.dp).background(Pale, CircleShape), contentAlignment = Alignment.Center) {
            NavGlyph(glyph, Deep)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Txt(label, 13, true)
            Txt(desc, 11, color = Muted)
        }
        Txt("›", 20, true, Deep)
    }
}

@Composable private fun NavGlyph(id: Int, color: Color) {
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
