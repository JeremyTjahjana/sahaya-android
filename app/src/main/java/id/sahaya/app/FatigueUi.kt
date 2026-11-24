package id.sahaya.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun fatigueTime(at: Instant): String = DateTimeFormatter.ofPattern("dd MMM uuuu · HH:mm 'WIB'", Locale.forLanguageTag("id-ID"))
    .withZone(FATIGUE_WIB).format(at)
private fun fatigueNumber(n: Double?) = n?.let { String.format(Locale.forLanguageTag("id-ID"), "%.1f", it) } ?: "—"
@Composable internal fun FatigueScoreBadge(result: FatigueResult, open: () -> Unit) {
    TextButton(onClick = open, modifier = Modifier.heightIn(min = 48.dp).testTag("fatigue-badge")) {
        Column {
            Txt("Skor lelah ${result.parts.score?.let { "$it/100" } ?: "—"}", 15, true)
            LinearProgressIndicator(progress = { (result.parts.score ?: 0) / 100f },
                modifier = Modifier.fillMaxWidth(), color = Color(0xFFF78E26), trackColor = Color(0xFFE3E6E3))
            if (result.parts.score == null) Txt("Data belum lengkap", 12)
        }
    }
}
@Composable private fun FatigueFacts(result: FatigueResult) {
    Txt("Terakhir dihitung ${fatigueTime(result.at)}", 12)
    Txt("Tidur efektif · ${fatigueNumber(result.sleepMinutes)} menit")
    HorizontalDivider()
    Txt("Berkendara tercatat · ${fatigueNumber(result.rideMinutes)} menit")
    HorizontalDivider()
    Txt("Menit saat prakiraan panas · ${fatigueNumber(result.hotMinutes)}")
    result.missing.forEach { reason -> Txt(when (reason) {
        FatigueMissing.SLEEP -> "Data tidur efektif belum tersedia."
        FatigueMissing.WAKE -> "Akhir tidur utama belum tersedia."
        FatigueMissing.RIDES -> "Cakupan perjalanan belum lengkap."
        FatigueMissing.WEATHER -> "Suhu atau kelembapan belum mencakup perjalanan."
    }, 13) }
    Txt("Berdasarkan perjalanan tercatat. Aktivitas di luar pencatatan tidak dinilai.", 12)
    Txt("Indeks prototipe, bukan diagnosis atau izin melanjutkan perjalanan.", 12)
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FatigueDetailSheet(result: FatigueResult, breaks: List<FatigueBreak> = emptyList(),
    close: () -> Unit, summary: () -> Unit, extra: @Composable () -> Unit = {}) {
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt("Skor lelah sekarang", 22, true)
            FatigueScoreBadge(result) {}
            FatigueFacts(result)
            extra()
            breaks.filter { it.confirmedAt <= result.at }.takeIf { it.isNotEmpty() }?.let {
                Txt("Rehat dikonfirmasi · ${fatigueNumber(it.sumOf { b -> b.span.minutes })} menit")
            }
            var expanded by remember { mutableStateOf(false) }
            TextButton(onClick = { expanded = !expanded }) { Txt("Cara skor dihitung", bold = true) }
            if (expanded) {
                val p = result.parts
                listOf("Tidur (30)" to p.sleep, "Terjaga (25)" to p.awake, "Jam WIB (15)" to p.clock,
                    "Berkendara (20)" to if (p.rideLong != null && p.rideShort != null) p.rideLong + p.rideShort else null,
                    "Panas (10)" to p.heat).forEach { (name, value) -> Txt("$name · ${fatigueNumber(value)} poin") }
                Txt("Total mentah · ${fatigueNumber(p.total)}", 12)
            }
            Button(onClick = summary, modifier = Modifier.fillMaxWidth()) { Text("Lihat ringkasan hari ini") }
        }
    }
}
@Composable internal fun FatigueDailyScreen(date: LocalDate, result: FatigueResult?, readings: List<FatigueResult> = emptyList(), recordedMinutes: Double? = null, snapshots: List<FatigueSnapshotRow> = emptyList(), back: () -> Unit) {
    Column(Modifier.fillMaxSize().testTag("fatigue-daily").verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(onClick = back) { Text("Kembali") }
        Txt("Ringkasan", 26, true)
        Txt(date.toString(), 16)
        if (result != null && result.at.atZone(FATIGUE_WIB).toLocalDate() == date) {
            FatigueScoreBadge(result) {}
            FatigueFacts(result)
            if (result.rideMinutes == null && recordedMinutes != null && recordedMinutes > 0)
                Txt("Tercatat sebagian · ${fatigueNumber(recordedMinutes)} menit bergerak")
        } else Txt("Data belum lengkap · Belum ada hasil tersimpan untuk tanggal ini.")
        Txt("Perubahan skor", 18, true)
        readings.filter { it.at.atZone(FATIGUE_WIB).toLocalDate() == date }.sortedBy { it.at }.takeLast(4).forEach {
            Txt("${fatigueTime(it.at)} · ${it.parts.score ?: "—"}/100")
        }
        snapshots.filter { Instant.ofEpochMilli(it.atWall).atZone(FATIGUE_WIB).toLocalDate() == date }.takeLast(4).forEach {
            Txt("${fatigueTime(Instant.ofEpochMilli(it.atWall))} · ${it.score}/100")
        }
        if (date == (result?.at ?: Instant.now()).atZone(FATIGUE_WIB).toLocalDate()) {
            Txt("Rencana tidur", 18, true)
            var wake by remember { mutableStateOf("") }
            var window by remember { mutableStateOf("") }
            OutlinedTextField(wake, { wake = it }, label = { Text("Jam bangun besok (HH:mm)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(window, { window = it }, label = { Text("Jendela waktu tidur (menit)") }, modifier = Modifier.fillMaxWidth())
            val now = result?.at ?: Instant.now()
            val plan = runCatching { fatigueSleepPlan(now, date.plusDays(1).atTime(java.time.LocalTime.parse(wake)).atZone(FATIGUE_WIB).toInstant(), window.toLong()) }.getOrNull()
            if (plan != null) Txt("${fatigueTime(plan.from)} sampai ${fatigueTime(plan.until)}${if (plan.shortened) " · Jendela tersisa lebih pendek" else ""}")
            Txt("Rencana ini tidak mengubah skor.", 12)
        }
    }
}
