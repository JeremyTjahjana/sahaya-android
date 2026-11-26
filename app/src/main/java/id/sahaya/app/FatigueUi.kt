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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FatigueGreen = Color(0xFF22B55E)
private val FatigueYellow = Color(0xFFF5B723)
private val FatigueOrange = Color(0xFFF58B23)
private val FatigueRed = Color(0xFFE53935)
private val FatigueGreenCta = Color(0xFF22B55E)
private val FatigueBorder = Color(0xFFD7E4D9)
private val FatigueMuted = Color(0xFF4F6255)

internal fun fatigueScoreColor(score: Int?): Color {
    if (score == null) return FatigueMuted
    val t = (score / 100f).coerceIn(0f, 1f)
    return if (t <= 0.5f) lerp(FatigueGreen, FatigueYellow, t * 2f)
    else lerp(FatigueYellow, FatigueRed, (t - 0.5f) * 2f)
}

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
        val softGradient = Brush.horizontalGradient(
            listOf(FatigueGreen.copy(alpha = 0.25f), FatigueYellow.copy(alpha = 0.25f), FatigueRed.copy(alpha = 0.25f)),
            startX = 0f,
            endX = size.width,
        )
        val gradient = Brush.horizontalGradient(listOf(FatigueGreen, FatigueYellow, FatigueRed), startX = 0f, endX = size.width)
        repeat(9) { i ->
            val left = i * (segment + gap)
            drawRoundRect(softGradient, Offset(left, 0f), Size(segment, size.height), CornerRadius(2.5.dp.toPx()))
            val fraction = (score / 100f * 9 - i).coerceIn(0f, 1f)
            if (fraction > 0) drawRoundRect(gradient, Offset(left, 0f), Size(segment * fraction, size.height), CornerRadius(2.5.dp.toPx()))
        }
    }
}
@Composable internal fun FatigueGradientBar(score: Int, modifier: Modifier = Modifier) {
    val clamped = (score / 100f).coerceIn(0f, 1f)
    Canvas(modifier.fillMaxWidth().height(16.dp)) {
        val barHeight = 10.dp.toPx()
        val top = (size.height - barHeight) / 2f
        val radius = CornerRadius(barHeight / 2f)
        val softGradient = Brush.horizontalGradient(
            listOf(FatigueGreen.copy(alpha = 0.28f), FatigueYellow.copy(alpha = 0.28f), FatigueRed.copy(alpha = 0.28f)),
            startX = 0f,
            endX = size.width,
        )
        val gradient = Brush.horizontalGradient(listOf(FatigueGreen, FatigueYellow, FatigueRed), startX = 0f, endX = size.width)
        drawRoundRect(softGradient, Offset(0f, top), Size(size.width, barHeight), radius)
        val fillWidth = (size.width * clamped).coerceAtLeast(barHeight)
        drawRoundRect(gradient, Offset(0f, top), Size(fillWidth, barHeight), radius)
        val thumbX = (size.width * clamped).coerceIn(barHeight / 2f, size.width - barHeight / 2f)
        drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(thumbX, size.height / 2f))
        drawCircle(fatigueScoreColor(score), radius = 4.5.dp.toPx(), center = Offset(thumbX, size.height / 2f))
    }
}
@Composable internal fun FatigueScoreBadge(result: FatigueResult, example: Boolean = false, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.testTag("fatigue-badge"), shape = RoundedCornerShape(14.dp),
        color = Color.White, border = BorderStroke(1.dp, FatigueBorder), shadowElevation = 1.dp) {
        Column(Modifier.heightIn(min = 64.dp).padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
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
    close: () -> Unit, summary: () -> Unit, example: Boolean = false, onHowCalculated: (() -> Unit)? = null, extra: @Composable () -> Unit = {}) {
    ModalBottomSheet(onDismissRequest = close, containerColor = Color.White, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=22.dp).padding(bottom=26.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Skor lelah sekarang", 22, true, modifier=Modifier.weight(1f))
                Txt(result.parts.score?.let { "$it/100" } ?: "—", 25, true, fatigueScoreColor(result.parts.score))
            }
            result.parts.score?.let { FatigueGradientBar(it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Dihitung ${fatigueTime(result.at)}", 12, color = FatigueMuted)
            }
            if (result.parts.score == null) Txt("Data belum lengkap", 14, true)
            FatigueFact("Tidur tercatat", rideDuration(result.sleepMinutes))
            if (result.sleepDebtHours > 0.05) {
                FatigueFact("Utang tidur (7 hari)", "${fatigueNumber(result.sleepDebtHours)} jam")
            }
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
            TextButton(onClick = { if (onHowCalculated != null) onHowCalculated() else expanded = !expanded }, modifier=Modifier.align(Alignment.CenterHorizontally)) {
                Txt("Cara skor dihitung", 14, true, OnboardingGreen)
            }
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
    breaks: List<FatigueBreak> = emptyList(), example: Boolean = false, back: () -> Unit) {
    val today = LocalDate.now(FATIGUE_WIB)
    val selected = result?.takeIf { it.at.atZone(FATIGUE_WIB).toLocalDate() == date }
    val points = (readings.filter { it.at.atZone(FATIGUE_WIB).toLocalDate()==date }.mapNotNull { r -> r.parts.score?.let { r.at to it } } +
        snapshots.filter { Instant.ofEpochMilli(it.atWall).atZone(FATIGUE_WIB).toLocalDate()==date }.map { Instant.ofEpochMilli(it.atWall) to it.score } +
        listOfNotNull(selected?.let { r -> r.parts.score?.let { r.at to it } }))
        .distinctBy { it.first }.sortedBy { it.first }.takeLast(4)
    val restMinutes = selected?.let { r -> breaks.filter { it.confirmedAt <= r.at }.sumOf { it.span.minutes }.toInt() } ?: 0
    val shownRide = dayRideMinutes ?: selected?.rideMinutes
    Column(Modifier.fillMaxSize().testTag("fatigue-daily").verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=back, modifier=Modifier.size(44.dp)) { NavGlyph(22, Color(0xFF1A2E22)) }
            Column(Modifier.weight(1f)) {
                Txt(if (date==today) "Ringkasan Hari Ini" else "Ringkasan", 23, true)
                Txt(date.format(DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.forLanguageTag("id-ID"))), 13, color = FatigueMuted)
            }
            Box(Modifier.size(42.dp).background(OnboardingMint, CircleShape), contentAlignment = Alignment.Center) {
                Art(R.drawable.v3_helmet, Modifier.size(28.dp))
            }
        }
        if (date==today) SummaryPlate("Rekomendasi tidur & istirahat") {
            var wakeMenu by remember { mutableStateOf(false) }
            var wakeOption by remember { mutableStateOf(java.time.LocalTime.of(5, 30)) }
            val rec = remember(selected?.parts?.score, wakeOption) {
                fatigueSleepRecommendation(selected?.parts?.score, wakeOption)
            }
            val fmt = DateTimeFormatter.ofPattern("HH.mm")
            val hoursLabel = if (rec.durationMinutes % 60 == 0) "${rec.durationMinutes / 60} jam" else "${rec.durationMinutes / 60} j ${rec.durationMinutes % 60} m"
            Txt("${rec.levelLabel} · ${rec.guidance}", 13, color = FatigueMuted)
            Box {
                Surface(onClick = { wakeMenu = true }, shape = CircleShape, color = Color(0xFFF8FAF8), border = BorderStroke(1.dp, FatigueBorder)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(22.dp).background(Color(0xFF1A2E22), CircleShape), contentAlignment = Alignment.Center) {
                            NavGlyph(15, Color.White)
                        }
                        Spacer(Modifier.width(10.dp))
                        Txt("Jam bangun besok: ${rec.wakeTime.format(fmt)} · $hoursLabel", 14, true, modifier = Modifier.weight(1f))
                    }
                }
                DropdownMenu(wakeMenu, { wakeMenu = false }) {
                    listOf(
                        java.time.LocalTime.of(4, 30),
                        java.time.LocalTime.of(5, 0),
                        java.time.LocalTime.of(5, 30),
                        java.time.LocalTime.of(6, 0),
                        java.time.LocalTime.of(6, 30),
                        java.time.LocalTime.of(7, 0),
                    ).forEach { time ->
                        DropdownMenuItem(text = { Txt("Bangun pukul ${time.format(fmt)}") }, onClick = { wakeOption = time; wakeMenu = false })
                    }
                }
            }
            Surface(color = OnboardingMint, shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    NavGlyph(21, Color(0xFF1A2E22))
                    Spacer(Modifier.width(10.dp))
                    Txt("Sisihkan waktu ${rec.bedTime.format(fmt)}–${rec.wakeTime.format(fmt)}", 15, true)
                }
            }
        }
        SummaryPlate("Cerita singkat${if (date==today) " hari ini" else ""}") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val story = when {
                        shownRide != null && selected?.hotMinutes != null && selected.hotMinutes > 0 ->
                            "Kamu berkendara ${rideDuration(shownRide)}. Sebanyak ${rideDuration(selected.hotMinutes)} bertepatan dengan prakiraan panas."
                        shownRide != null ->
                            "Berkendara tercatat: ${rideDuration(shownRide)}."
                        else -> "Belum ada catatan berkendara hari ini."
                    }
                    Txt(story, 15, true)
                    selected?.parts?.score?.let { score ->
                        val statusText = when {
                            score >= 65 -> "Kelelahan tinggi ($score/100)"
                            score >= 35 -> "Kelelahan sedang ($score/100)"
                            else -> "Kelelahan ringan ($score/100)"
                        }
                        Txt("Skor lelah: $statusText", 13, true, fatigueScoreColor(score))
                    }
                    if (selected?.rideMinutes == null && recordedMinutes != null) {
                        Txt("Tercatat sebagian · ${rideDuration(recordedMinutes)} bergerak", 12, color = FatigueMuted)
                    }
                }
                Art(R.drawable.v3_helmet, Modifier.size(56.dp))
            }
            if (restMinutes > 0) {
                Surface(color = OnboardingMint, shape = RoundedCornerShape(14.dp)) {
                    Txt("Rehat terkonfirmasi: $restMinutes mnt", 14, true, Color(0xFF1A2E22), modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
            Txt("Berhenti biasa tidak dihitung rehat", 12, color = FatigueMuted)
        }
        if (points.isNotEmpty()) SummaryPlate("Perubahan yang penting") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
                points.forEachIndexed { index, (at, score) ->
                    val dotColor = fatigueScoreColor(score)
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
    }
}

@Composable
internal fun FatigueHowCalculatedScreen(result: FatigueResult?, back: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, modifier = Modifier.size(44.dp)) { NavGlyph(22, Color(0xFF1A2E22)) }
            Column(Modifier.weight(1f)) {
                Txt("Cara Skor Dihitung", 23, true)
                Txt("Panduan metrik kelelahan 0–100", 12, color = FatigueMuted)
            }
            Box(Modifier.size(42.dp).background(OnboardingMint, CircleShape), contentAlignment = Alignment.Center) {
                NavGlyph(18, OnboardingGreen)
            }
        }
        SummaryPlate("Skala Kelelahan (0–100)") {
            FatigueGradientBar(result?.parts?.score ?: 100)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("0 · Bugar", 11, true, FatigueGreen)
                Txt("50 · Sedang", 11, true, FatigueOrange)
                Txt("100 · Lelah", 11, true, FatigueRed)
            }
            result?.parts?.score?.let { score ->
                Surface(color = OnboardingFog, shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Txt("Skor saat ini", 13, true)
                        Txt("$score / 100", 18, true, fatigueScoreColor(score))
                    }
                }
            }
        }
        SummaryPlate("6 Faktor Penilaian") {
            val p = result?.parts
            val factors = listOf(
                Triple("Durasi Tidur 24 Jam (Maks 30)", "Kurang dari 7 jam tidur dalam 24 jam terakhir menambah poin kelelahan.", p?.sleep),
                Triple("Utang Tidur Kumulatif 7 Hari (+Maks 15)", "Akumulasi kekurangan tidur (< 7 jam/malam) selama 6 hari sebelumnya menambah beban lelah kronis.", p?.sleepDebt),
                Triple("Lama Terjaga (Maks 25)", "Terjaga lebih dari 12 jam berturut-turut meningkatkan beban kantuk.", p?.awake),
                Triple("Beban Berkendara (Maks 20)", "Akumulasi jam narik dan beban perjalanan terbaru. Rehat terkonfirmasi menurunkan beban pendek.", if (p?.rideLong != null && p.rideShort != null) p.rideLong + p.rideShort else null),
                Triple("Jam Rawan WIB (Maks 15)", "Berkendara pada pukul 00.00–06.00 atau 14.00–16.00 memiliki risiko kantuk biologis lebih tinggi.", p?.clock),
                Triple("Paparan Panas (Maks 10)", "Berkendara saat indeks panas tinggi mempercepat penurunan stamina.", p?.heat),
            )
            factors.forEachIndexed { idx, (title, desc, pts) ->
                if (idx > 0) HorizontalDivider(color = Color(0xFFE6ECE8))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Txt(title, 14, true)
                        Txt(desc, 12, color = FatigueMuted)
                    }
                    if (pts != null) {
                        Spacer(Modifier.width(8.dp))
                        Surface(color = OnboardingMint, shape = CircleShape) {
                            Txt("+${fatigueNumber(pts)}", 12, true, OnboardingGreen, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
        Txt("Skor ini adalah panduan pendamping kerja berdasarkan data 24 jam terakhir, bukan diagnosis medis.", 12, color = FatigueMuted)
    }
}
