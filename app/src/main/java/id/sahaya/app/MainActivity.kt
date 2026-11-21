package id.sahaya.app

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Leaf = Color(0xFF2EC466)
private val Mint = Color(0xFF8CE9AD)
private val Orange = Color(0xFFF78E26)
private val Fog = Color(0xFFF4F7F4)
private val Ink = Color(0xFF1A2E22)
private val Deep = Color(0xFF11663B)
private val Muted = Color(0xFF465A4C)
private val Line = Color(0xFFD7E4D9)
private val Pale = Color(0xFFDFF4E4)
private val Warm = Color(0xFFFFE3C7)
@OptIn(ExperimentalTextApi::class)
private val Jakarta = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(750)))
)
private val tabs = listOf("Beranda", "Kondisi", "Kinerja", "Maps", "Settings")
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(0xFFF4F7F4.toInt(), 0xFFF4F7F4.toInt()), navigationBarStyle = SystemBarStyle.light(0xFFFFFFFF.toInt(), 0xFFF4F7F4.toInt()))
        val prefs = getSharedPreferences("work", MODE_PRIVATE)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Leaf, onPrimary = Ink, surface = Color.White, background = Fog, onSurface = Ink, secondaryContainer = Mint)) {
            Surface(color = Fog, modifier = Modifier.fillMaxSize()) { Sahaya(prefs) }
        } }
    }
}

private fun SharedPreferences.profile() = ProfileDraft(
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

@Composable private fun Sahaya(prefs: SharedPreferences) {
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
    var news by rememberSaveable { mutableStateOf(prefs.getBoolean("preview_news", true)) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    val finish = { prefs.save(draft); profile = prefs.profile(); stage = -1; editor = -1; areaEdit = false }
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
                                i == 7 -> notice = "Lokasi tidak diakses pada build uji desain. Peta hanya ilustrasi."
                                editor >= 0 -> finish()
                                else -> { stage++; areaEdit = false }
                            }
                        }, onSkip = {
                            if (i == 2) { draft = draft.copy(age = -1); if (editor >= 0) finish() else stage++ }
                            if (i == 7) finish()
                        })
                }
            }
            else -> Dashboard(profile, tab, { tab = it }, news, { news = it; prefs.edit().putBoolean("preview_news", it).apply() },
                edit = { editor = it; draft = profile; areaEdit = profile.area != "Kota Bogor" },
                onInfo = { notice = it }, oldWork = prefs.getLong("lastWork", -1L))
        }
    }
    notice?.let { msg ->
        AlertDialog(onDismissRequest = { notice = null }, title = { Txt("SAHAYA", 19, true) }, text = { Txt(msg, 14) },
            confirmButton = { TextButton(onClick = { notice = null; if (stage == 7) finish() }) { Txt(if (stage == 7) "Lanjut tanpa izin" else "Tutup", 13, true) } })
    }
}

@Composable private fun Txt(t: String, z: Int = 14, bold: Boolean = false, color: Color = Ink, modifier: Modifier = Modifier, max: Int = Int.MAX_VALUE) {
    Text(t, modifier, style = TextStyle(color = color, fontFamily = Jakarta, fontSize = z.sp, lineHeight = (z * 1.28f).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal), maxLines = max, overflow = TextOverflow.Ellipsis)
}
@Composable private fun Gap(n: Int) = Spacer(Modifier.height(n.dp))
@Composable private fun Art(id: Int, modifier: Modifier, desc: String? = null, scale: ContentScale = ContentScale.Fit) = Image(painterResource(id), desc, modifier, contentScale = scale)
@Composable private fun Chip(text: String = "Contoh", fill: Color = Pale) {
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
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 99.dp)) { Chip("Pilot Kota Bogor") }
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
                7 -> Plate(Modifier.fillMaxWidth()) { Column(Modifier.padding(15.dp)) { Txt("Posisimu tidak tampil ke driver lain.", 13, true); Gap(7); Txt("Pada build uji ini lokasi tidak diakses.", 12, color = Muted) } }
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

@Composable private fun Dashboard(p: ProfileDraft, tab: Int, navigate: (Int) -> Unit, showNews: Boolean, setNews: (Boolean) -> Unit, edit: (Int) -> Unit, onInfo: (String) -> Unit, oldWork: Long) {
    val headline = localHeadline(showNews, p.area)
    Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().fillMaxHeight()) {
        key(tab) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Gap(10)
                when (tab) {
                    0 -> Home(p, navigate)
                    1 -> Conditions(p.area)
                    2 -> Performance(oldWork)
                    3 -> Maps()
                    4 -> Settings(p, edit, showNews, setNews, onInfo)
                }
                Gap(12)
            }
        }
        if (headline != null) {
            HorizontalDivider(thickness = 2.dp, color = Orange)
            Row(Modifier.fillMaxWidth().background(Warm).clickable(role = Role.Button) { onInfo("Contoh kabar lokal: $headline. Ini bukan laporan aktual.") }
            .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                NavGlyph(5, Ink); Spacer(Modifier.width(9.dp)); Column(Modifier.weight(1f)) { Txt("Kabar lokal · Contoh", 11, true); Txt(headline, 11, max = 1) }; Txt("›", 19, true)
            }
        }
        HorizontalDivider(color = Line)
        Row(Modifier.fillMaxWidth().background(Color.White), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { j, label ->
                Column(Modifier.weight(1f).heightIn(min = 55.dp).selectable(tab == j, role = Role.Tab, onClick = { navigate(j) }).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.width(42.dp).height(23.dp).background(if (tab == j) Mint else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) { NavGlyph(j, if (tab == j) Ink else Muted) }
                    Txt(label, 10, tab == j)
                }
            }
        }
    }
}

@Composable private fun Home(p: ProfileDraft, nav: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) { Txt("Halo, ${p.name.ifBlank { "Kang Budi" }}", 29, true, max = 2); if (p.name.isBlank()) { Gap(4); Chip("Contoh profil") } }
        Art(R.drawable.v3_helmet, Modifier.size(50.dp))
    }
    Gap(10)
    Row(Modifier.background(Mint, RoundedCornerShape(11.dp)).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(Deep, CircleShape)); Spacer(Modifier.width(7.dp)); Txt("Pencatatan otomatis belum aktif", 11, true)
    }
    Gap(15)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple("Titik rehat", R.drawable.v3_rest, 3), Triple("Cek BBM", R.drawable.v3_fuel, 1), Triple("Jam kerja", R.drawable.v3_clock, 2)).forEach { (label, art, go) ->
            Plate(Modifier.weight(1f).clip(RoundedCornerShape(17.dp)).clickable(role = Role.Button) { nav(go) }) {
                Column(Modifier.fillMaxWidth().heightIn(min = 84.dp).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Art(art, Modifier.size(50.dp, 46.dp)); Txt(label, 11, true)
                }
            }
        }
    }
    Gap(14); WeatherPair(); Gap(14)
    Plate(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).clickable(role = Role.Button) { nav(3) }) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Txt("Lokasi kamu", 14, true); Chip() }
            Txt("Hanya terlihat oleh kamu · Kota Bogor", 11, color = Muted); Gap(8)
            Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(14.dp))) {
                Art(R.drawable.v3_map_example, Modifier.matchParentSize(), "Titik posisi sendiri, Contoh", ContentScale.Crop)
                Box(Modifier.align(Alignment.BottomStart).padding(5.dp)) { Chip("Peta ilustratif", Color.White) }
            }
        }
    }
    Gap(12)
    Plate(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).clickable(role = Role.Button) { nav(3) }) {
        Row(Modifier.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(Pale, CircleShape), contentAlignment = Alignment.Center) { Art(R.drawable.v3_rest, Modifier.size(37.dp)) }
            Spacer(Modifier.width(9.dp)); Column(Modifier.weight(1f)) { Txt("Warung Teduh · Contoh", 12, true); Txt("450 m · Teduh · Toilet dilaporkan", 10, color = Muted) }; Txt("›", 19, true)
        }
    }
}

@Composable private fun WeatherPair() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (air in listOf(false, true)) {
            Plate(Modifier.weight(1f).aspectRatio(1f)) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(11.dp)) {
                    val artSize = (maxWidth * (if (maxWidth < 115.dp) 0.34f else 0.38f)).coerceAtMost(57.dp)
                    val valueSize = if (maxWidth < 115.dp) 19 else 22
                    Art(if (air) R.drawable.v3_air else R.drawable.v3_weather, Modifier.size(artSize).align(Alignment.CenterEnd))
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Column { Txt(if (air) "Kualitas udara" else "Cuaca", 12, true, max = 2); Gap(3); Chip() }
                        Txt(if (air) "AQI 42" else "27°C", valueSize, true, modifier = Modifier.fillMaxWidth(0.74f), max = 1)
                        Txt(if (air) "Baik" else "Cerah berawan", 11, true, max = 2)
                    }
                }
            }
        }
    }
}

@Composable private fun Header(title: String, sub: String) { Txt(title, 30, true); Gap(4); Txt(sub, 12, color = Muted); Gap(16) }
@Composable private fun Conditions(area: String) {
    Header("Kondisi", "Wilayah pilihan: $area · Data cuaca: Contoh Bogor"); WeatherPair(); Gap(18)
    Txt("Cuaca per jam · Contoh", 17, true); Gap(9)
    Plate(Modifier.fillMaxWidth()) { Row(Modifier.fillMaxWidth().padding(11.dp), horizontalArrangement = Arrangement.SpaceAround) {
        listOf("10.00" to "27°", "11.00" to "29°", "12.00" to "30°", "13.00" to "29°").forEach { (h,t) -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(h, 10); Art(R.drawable.v3_weather, Modifier.size(38.dp)); Txt(t, 13, true) } }
    } }; Gap(18)
    Txt("Harga BBM · Contoh", 17, true); Gap(9)
    Plate(Modifier.fillMaxWidth()) { listOf("Pertalite" to "Rp10.000/L", "Pertamax" to "Rp12.500/L").forEach { (label, v) ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Art(R.drawable.v3_fuel, Modifier.size(24.dp)); Spacer(Modifier.width(8.dp)); Txt(label, 12, true, modifier = Modifier.weight(1f)); Txt(v, 12, true) }
    } }; Gap(12); Txt("Sumber: data ilustratif · Tidak diperbarui otomatis.", 11, color = Muted)
}

@Composable private fun Performance(last: Long) {
    var week by rememberSaveable { mutableStateOf(false) }
    Header("Kinerja", "Riwayat jam kerja")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Hari ini", "Minggu ini").forEachIndexed { j, label ->
        FilterChip(selected = (j == 1) == week, onClick = { week = j == 1 }, label = { Txt(label, 12, true) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Mint), modifier = Modifier.heightIn(min = 48.dp))
    } }; Gap(10)
    Plate(Modifier.fillMaxWidth(), Pale) { Column(Modifier.padding(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Txt("Durasi kerja tercatat", 12, true); Chip() }; Gap(7); Txt(if (week) "16 j 40 m" else "2 j 18 m", 30, true)
    } }; Gap(17); Txt("Jam kerja mingguan · Contoh", 17, true); Gap(9)
    Plate(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceAround) {
            val values = listOf(49,67,58,70,75,40,0)
            days.forEachIndexed { j, day -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(80.dp), contentAlignment = Alignment.BottomCenter) { Box(Modifier.width(17.dp).height(maxOf(3, values[j]).dp).background(if (j == 5) Orange else Leaf, RoundedCornerShape(5.dp))) }; Gap(5); Txt(day, 10)
            } }
        }
    }; Gap(16); Txt("Riwayat · Contoh", 17, true); Gap(6)
    listOf((if (week) "Sabtu" else "Hari ini") to "2 j 18 m", "Jumat" to "5 j 12 m", "Kamis" to "3 j 48 m").forEach { (d,t) -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { Txt(d, 13); Txt(t, 13, true) }; HorizontalDivider(color = Line) }
    if (last >= 0) { Gap(12); Txt("Arsip uji 0.1.0: ${last / 60000} menit (catatan lokal)", 11, color = Muted) }
    Gap(13); Txt("Berhenti tidak otomatis tercatat sebagai rehat.", 11, color = Muted)
}

private val examplePlaces = listOf("Warung Teduh", "Saung Singgah", "Kedai Taman")
@Composable private fun Maps() {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Pale)) {
        Art(listOf(R.drawable.v3_map_toilet, R.drawable.v3_map_shade, R.drawable.v3_map_parking)[filter], Modifier.matchParentSize(), "Peta ilustratif dengan posisi sendiri dan tempat rehat contoh. Bukan lokasi perangkat.", ContentScale.FillBounds)
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            Plate(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 11.dp, vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Txt("Maps", 27, true); Chip("Kota Bogor · Contoh") }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) { listOf("Toilet", "Teduh", "Parkir").forEachIndexed { j, label ->
                        FilterChip(selected = filter == j, onClick = { filter = j }, label = { Txt(label, 11, true) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Mint), modifier = Modifier.heightIn(min = 48.dp))
                    } }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Box(Modifier.height((maxWidth * 1.08f).coerceIn(235.dp, 395.dp)), contentAlignment = Alignment.BottomStart) { Chip("Titik dan posisi · Contoh", Color.White) }
            }
            Gap(9)
            Plate(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Txt(examplePlaces[filter], 17, true, modifier = Modifier.weight(1f)); Chip() }
                Gap(6); Txt(listOf("450 m perkiraan · Toilet dilaporkan", "650 m perkiraan · Tempat teduh", "800 m perkiraan · Parkir dilaporkan")[filter], 12, color = Muted)
                Gap(5); Txt(listOf("Parkir belum diketahui", "Toilet belum diketahui", "Area teduh belum diketahui")[filter], 12, color = Muted)
                Gap(8); Chip("Dikonfirmasi · Contoh")
            } }
        }
    }
}

@Composable private fun Settings(p: ProfileDraft, edit: (Int) -> Unit, news: Boolean, setNews: (Boolean) -> Unit, info: (String) -> Unit) {
    var group by rememberSaveable { mutableIntStateOf(-1) }
    val choices = listOf(listOf(1 to "Nama panggilan", 2 to "Usia (opsional)"), listOf(3 to "Aplikasi yang dipakai", 4 to "Lama menjadi driver"), listOf(5 to "Wilayah kerja", 6 to "Hari dan jam kerja"))
    val labels = listOf("Profil", "Aplikasi ojol", "Area dan jadwal")
    Header("Settings", "Profil, jadwal, dan privasi")
    Plate(Modifier.fillMaxWidth(), Pale) { Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(43.dp).background(Mint, CircleShape), contentAlignment = Alignment.Center) { NavGlyph(6, Ink) }
        Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Txt(p.name.ifBlank { "Kang Budi" }, 17, true); Txt("Profil · ${p.area}", 12, color = Muted) }
        if (p.name.isBlank()) Chip()
    } }; Gap(12)
    SettingRow(labels[0], "Nama panggilan dan usia", 6) { group = 0 }
    SettingRow(labels[1], "Aplikasi dan pengalaman", 4) { group = 1 }
    SettingRow(labels[2], "Wilayah, hari, serta jam kerja", 7) { group = 2 }
    SettingRow("Pengingat", "Kabar contoh dan status pengingat", 5) { group = 3 }
    SettingRow("Izin dan privasi", "Lokasi tidak diakses di versi uji", 3) { info("Build ini tidak meminta akses lokasi, tidak menampilkan driver lain, dan tidak mengirim profil ke server.") }
    if (group >= 0) AlertDialog(onDismissRequest = { group = -1 }, title = { Txt(labels.getOrNull(group) ?: "Pengingat", 19, true) }, text = {
        Column {
            if (group == 3) {
                Txt("Notifikasi pengingat belum aktif di versi uji.", 13); Gap(8)
                Row(verticalAlignment = Alignment.CenterVertically) { Txt("Tampilkan kabar contoh", 13, true, modifier = Modifier.weight(1f)); Switch(news, onCheckedChange = setNews) }
            } else choices.getOrNull(group).orEmpty().forEach { (step, label) ->
                TextButton(onClick = { group = -1; edit(step) }) { Txt(label, 14, true) }
            }
        }
    }, confirmButton = { TextButton(onClick = { group = -1 }) { Txt("Tutup", 13, true) } })
}
@Composable private fun SettingRow(label: String, desc: String, glyph: Int, click: () -> Unit) {
    Plate(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).clickable(role = Role.Button, onClick = click)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).background(Pale, CircleShape), contentAlignment = Alignment.Center) { NavGlyph(glyph, Deep) }
            Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Txt(label, 13, true); Txt(desc, 11, color = Muted) }; Txt("›", 20, true)
        }
    }; Gap(7)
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
            else -> { line(3 to 4,17 to 4,17 to 16,3 to 16,3 to 4); line(6 to 8,14 to 8); line(6 to 12,13 to 12) }
        }
    }
}
