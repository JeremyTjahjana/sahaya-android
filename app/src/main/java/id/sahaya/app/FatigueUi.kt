package id.sahaya.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FatigueOrange = Color(0xFFF58B23)
private val FatigueGreenCta = Color(0xFF22B55E)
private val FatigueBorder = Color(0xFFD7E4D9)
private val FatigueMuted = Color(0xFF4F6255)

internal fun fatigueTime(at: Instant): String = DateTimeFormatter.ofPattern("dd MMM uuuu · HH:mm 'WIB'", Locale.forLanguageTag("id-ID"))
    .withZone(FATIGUE_WIB).format(at)
private fun fatigueNumber(n: Double?) = n?.let { String.format(Locale.forLanguageTag("id-ID"), "%.1f", it) } ?: "—"
internal fun rideDuration(minutes: Double?): String {
    if (minutes == null) return "—"
    val m = minutes.toLong().coerceAtLeast(0)
    return if (m < 60) "$m menit" else "${m/60} j ${m%60} m"
}
@Composable internal fun FatigueSegments(score: Int?, modifier: Modifier = Modifier) {
    if (score == null) return
    Canvas(modifier.fillMaxWidth().height(9.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(score.toFloat(), 0f..100f) }) {
        val gap = 3.dp.toPx()
        val segment = (size.width - 8 * gap) / 9
        repeat(9) { i ->
            val left = i * (segment + gap)
            drawRoundRect(Color(0xFFE2E4E6), Offset(left, 0f), Size(segment, size.height), CornerRadius(2.5.dp.toPx()))
            val fraction = (score / 100f * 9 - i).coerceIn(0f, 1f)
            if (fraction > 0) drawRoundRect(FatigueOrange, Offset(left, 0f), Size(segment * fraction, size.height), CornerRadius(2.5.dp.toPx()))
        }
    }
}
@Composable internal fun FatigueScoreBadge(result: FatigueResult, example: Boolean = false, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.testTag("fatigue-badge"), shape = RoundedCornerShape(14.dp),
        color = Color.White, border = BorderStroke(1.dp, FatigueBorder), shadowElevation = 1.dp) {
        Column(Modifier.heightIn(min = 64.dp).padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (example) Txt("Contoh", 10, color = FatigueMuted, modifier = Modifier.align(Alignment.End))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Skor lelah ›", 12, true)
                Txt(result.parts.score?.let { "$it/100" } ?: "—", 14, true)
            }
            FatigueSegments(result.parts.score)
            if (result.parts.score == null) Txt("Data belum lengkap", 11, color = FatigueMuted)
        }
    }
}
@Composable private fun FatigueFact(label: String, value: String) {
    HorizontalDivider(color = Color(0xFFE4EAE6))
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 15, modifier = Modifier.weight(1f)); Txt(value, 16, true)
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FatigueDetailSheet(result: FatigueResult, breaks: List<FatigueBreak> = emptyList(),
    close: () -> Unit, summary: () -> Unit, example: Boolean = false, extra: @Composable () -> Unit = {}) {
    ModalBottomSheet(onDismissRequest = close, containerColor = Color.White, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=22.dp).padding(bottom=26.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Skor lelah sekarang", 22, true, modifier=Modifier.weight(1f))
                Txt(result.parts.score?.let { "$it/100" } ?: "—", 25, true, FatigueOrange)
            }
            if (result.parts.score != null) LinearProgressIndicator(
                progress = { result.parts.score!! / 100f },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                color = FatigueOrange, trackColor = Color(0xFFE5E7E9), strokeCap = StrokeCap.Round
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Dihitung ${fatigueTime(result.at)}", 12, color = FatigueMuted)
                if (example) Surface(shape = CircleShape, color = Color(0xFFF3F6F4), border = BorderStroke(1.dp, FatigueBorder)) {
                    Txt("Contoh", 11, true, FatigueMuted, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
                }
            }
            if (result.parts.score == null) Txt("Data belum lengkap", 14, true)
            FatigueFact("Tidur tercatat", rideDuration(result.sleepMinutes))
            FatigueFact("Berkendara tercatat", rideDuration(result.rideMinutes))
            FatigueFact("Di jalan saat prakiraan panas", rideDuration(result.hotMinutes))
            val rest = breaks.filter { it.confirmedAt <= result.at }.sumOf { it.span.minutes }
            if (rest > 0) Surface(color=OnboardingMint, shape=RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt("Rehat terkonfirmasi: ${rest.toInt()} mnt", 15, true, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Art(R.drawable.v3_helmet, Modifier.size(30.dp))
                }
            }
            extra()
            var expanded by remember { mutableStateOf(false) }
            TextButton(onClick = { expanded = !expanded }, modifier=Modifier.align(Alignment.CenterHorizontally)) { Txt("Cara skor dihitung", 14, true, OnboardingGreen) }
            if (expanded) {
                Surface(color = OnboardingFog, shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        val p = result.parts
                        listOf("Tidur (30)" to p.sleep, "Terjaga (25)" to p.awake, "Jam WIB (15)" to p.clock,
                            "Berkendara (20)" to if (p.rideLong != null && p.rideShort != null) p.rideLong + p.rideShort else null,
                            "Panas (10)" to p.heat).forEach { (name, value) -> Txt("$name · ${fatigueNumber(value)} poin", 13) }
                        Txt("Total mentah · ${fatigueNumber(p.total)}", 12, color = FatigueMuted)
                        result.missing.forEach { Txt(when(it) {
                            FatigueMissing.SLEEP -> "Data tidur efektif belum tersedia."
                            FatigueMissing.WAKE -> "Akhir tidur utama belum tersedia."
                            FatigueMissing.RIDES -> "Cakupan perjalanan belum lengkap."
                            FatigueMissing.WEATHER -> "Prakiraan belum mencakup perjalanan."
                        }, 13) }
                        Txt("Berdasarkan perjalanan tercatat dalam 24 jam terakhir. Aktivitas di luar pencatatan tidak dinilai.", 12, color = FatigueMuted)
                        Txt("Indeks prototipe, bukan diagnosis atau izin melanjutkan perjalanan.", 12, color = FatigueMuted)
                    }
                }
            }
            Button(onClick = summary, modifier = Modifier.fillMaxWidth().heightIn(min=50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = FatigueGreenCta, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp)) {
                Txt("Lihat ringkasan hari ini", 15, true, Color.White)
                Spacer(Modifier.width(6.dp))
                Txt("→", 16, true, Color.White)
            }
        }
    }
}
@Composable private fun SummaryPlate(title: String, badge: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape=RoundedCornerShape(18.dp), color=Color.White, border = BorderStroke(1.dp, FatigueBorder), shadowElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt(title, 20, true, modifier = Modifier.weight(1f))
                if (badge != null) Surface(shape = CircleShape, color = Color(0xFFF0F4F1)) {
                    Txt(badge, 11, true, FatigueMuted, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
            content()
        }
    }
}
@Composable internal fun FatigueDailyScreen(date: LocalDate, result: FatigueResult?, readings: List<FatigueResult> = emptyList(),
    recordedMinutes: Double? = null, snapshots: List<FatigueSnapshotRow> = emptyList(), dayRideMinutes: Double? = null,
    example: Boolean = false, back: () -> Unit) {
    val today = LocalDate.now(FATIGUE_WIB)
    val selected = result?.takeIf { it.at.atZone(FATIGUE_WIB).toLocalDate() == date }
    val points = (readings.filter { it.at.atZone(FATIGUE_WIB).toLocalDate()==date }.mapNotNull { r -> r.parts.score?.let { r.at to it } } +
        snapshots.filter { Instant.ofEpochMilli(it.atWall).atZone(FATIGUE_WIB).toLocalDate()==date }.map { Instant.ofEpochMilli(it.atWall) to it.score })
        .distinctBy { it.first }.sortedBy { it.first }.takeLast(4)
    Column(Modifier.fillMaxSize().testTag("fatigue-daily").verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=back, modifier=Modifier.size(44.dp)) { NavGlyph(22, Color(0xFF1A2E22)) }
            Column(Modifier.weight(1f)) {
                Txt(if (date==today) "Ringkasan Hari Ini" else "Ringkasan", 23, true)
                Txt(date.format(DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.forLanguageTag("id-ID"))) + if (example) " · Contoh" else "", 13, color = FatigueMuted)
            }
            Box(Modifier.size(42.dp).background(OnboardingMint, CircleShape), contentAlignment = Alignment.Center) {
                Art(R.drawable.v3_helmet, Modifier.size(28.dp))
            }
        }
        SummaryPlate("Cerita singkat${if (date==today) " hari ini" else ""}") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt("Berkendara tercatat: ${dayRideMinutes?.let { "${it.toInt()} mnt" } ?: "Belum ada catatan berkendara"}", 16, true)
                    selected?.let { r ->
                        Txt("Skor lelah ${r.parts.score?.let { "$it/100" } ?: "—"} · ${rideDuration(r.hotMinutes)} saat panas.", 13, color = FatigueMuted)
                        if (r.rideMinutes==null && recordedMinutes!=null) Txt("Tercatat sebagian · ${rideDuration(recordedMinutes)} bergerak", 12, color = FatigueMuted)
                    } ?: Txt("Belum ada hasil skor tersimpan untuk tanggal ini.", 13, color = FatigueMuted)
                }
                Art(R.drawable.v3_helmet, Modifier.size(56.dp))
            }
            if (selected != null && selected.rideMinutes != null) {
                Surface(color = OnboardingMint, shape = RoundedCornerShape(14.dp)) {
                    Txt("Kalender WIB · Hanya interval GPS bergerak pada tanggal ini.", 12, true, OnboardingGreen, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
            Txt("Berhenti biasa tidak dihitung rehat.", 12, color = FatigueMuted)
        }
        if (points.isNotEmpty()) SummaryPlate("Perubahan yang penting") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
                points.forEachIndexed { index, (at, score) ->
                    val dotColor = when {
                        score >= 55 -> FatigueOrange
                        index > 0 && score < points[index - 1].second -> FatigueGreenCta
                        else -> Color(0xFF9EA6A1)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.Center) {
                            if (points.size > 1) {
                                Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                                    val mid = size.width / 2f
                                    if (index > 0) drawLine(Color(0xFFC5CEC8), Offset(0f, size.height / 2f), Offset(mid, size.height / 2f), strokeWidth = 2.5.dp.toPx())
                                    if (index < points.lastIndex) drawLine(Color(0xFFC5CEC8), Offset(mid, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 2.5.dp.toPx())
                                }
                            }
                            Box(Modifier.size(18.dp).background(dotColor, CircleShape))
                        }
                        Txt("${DateTimeFormatter.ofPattern("HH.mm").withZone(FATIGUE_WIB).format(at)} · $score/100", 12, true)
                    }
                }
            }
        }
        if (date==today) SummaryPlate("Rencana tidur malam ini", badge = "Opsional") {
            var expanded by remember { mutableStateOf(false) }
            var wake by remember { mutableStateOf("") }
            var window by remember { mutableStateOf("") }
            Surface(onClick = { expanded = !expanded }, shape = CircleShape, color = Color(0xFFF8FAF8), border = BorderStroke(1.dp, FatigueBorder)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(22.dp).background(Color(0xFF1A2E22), CircleShape), contentAlignment = Alignment.Center) {
                        NavGlyph(15, Color.White)
                    }
                    Spacer(Modifier.width(10.dp))
                    Txt("Atur jam bangun besok", 14, true, modifier = Modifier.weight(1f))
                }
            }
            if (expanded) {
                OutlinedTextField(wake, { wake=it }, label={Txt("Jam bangun besok (HH:mm)")}, modifier=Modifier.fillMaxWidth(), singleLine=true, shape = RoundedCornerShape(12.dp))
                OutlinedTextField(window, { window=it }, label={Txt("Jendela waktu tidur (menit)")}, modifier=Modifier.fillMaxWidth(), singleLine=true, shape = RoundedCornerShape(12.dp))
                val now=Instant.now()
                val plan=runCatching { fatigueSleepPlan(now, date.plusDays(1).atTime(java.time.LocalTime.parse(wake)).atZone(FATIGUE_WIB).toInstant(), window.toLong()) }.getOrNull()
                if (plan!=null) Surface(color = OnboardingMint, shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        NavGlyph(21, Color(0xFF1A2E22))
                        Spacer(Modifier.width(10.dp))
                        Txt("Sisihkan waktu ${fatigueTime(plan.from)} sampai ${fatigueTime(plan.until)}${if (plan.shortened) " · Jendela tersisa lebih pendek" else ""}", 14, true)
                    }
                } else if (wake.isNotBlank() || window.isNotBlank()) Txt("Isi jam valid dan jendela 1–1440 menit.", 13)
            }
            Txt("Rencana ini tidak mengubah skor.", 12, color = FatigueMuted)
        }
    }
}
