package id.sahaya.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime

@Composable internal fun fatigueQaResult(day: LocalDate): FatigueResult? = FatigueQaState.session.appliedFor(day)

@Composable internal fun FatigueQaEntry(legacyActive: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { FatigueQaState.session.open(LocalDate.now(FATIGUE_WIB)); open = true }, modifier = Modifier.testTag("qa-entry")) { Txt("Mode Dev", 16, true) }
    if (open) androidx.compose.ui.window.Dialog(onDismissRequest = { open = false },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = OnboardingFog) { FatigueQaForm(FatigueQaState.session) { open = false } }
    }
}

@Composable internal fun FatigueQaForm(session: QaSession, close: () -> Unit) {
    BackHandler { close() }
    val draft = session.draft
    val calculation = qaCalculate(session.day, draft)
    var clockMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            TextButton(onClick = close, modifier = Modifier.align(Alignment.CenterStart), contentPadding = PaddingValues(end = 12.dp)) {
                Txt("‹  Kembali", 15, true)
            }
            Txt("Mode Dev", 22, true, modifier = Modifier.align(Alignment.Center))
        }
        Surface(color = Color(0xFFDC7A19), shape = CircleShape) {
            Txt("DEVELOPER MODE ACTIVE", 12, true, Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        Txt("Hanya proyeksi Skor Lelah. Data GPS, cuaca, peta dan riwayat tetap memakai sumber aslinya.", 12, color = Color(0xFF4F6255))
        QaCard("Hasil uji Skor Lelah") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Txt("${calculation.result?.parts?.score ?: "—"} / 100", 36, true, modifier = Modifier.testTag("qa-output"))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NavGlyph(18, Color(0xFF1A2E22))
                    FatigueSegments(calculation.result?.parts?.score, Modifier.weight(1f))
                }
                calculation.result?.parts?.let { p ->
                    Txt("Tidur & Terjaga: +${qaPoints((p.sleep ?: 0.0) + (p.awake ?: 0.0))} | Berkendara: +${qaPoints((p.rideLong ?: 0.0) + (p.rideShort ?: 0.0))} | Panas: +${qaPoints(p.heat ?: 0.0)} | Jam Rawan: +${qaPoints(p.clock)}", 12, color = Color(0xFF4F6255))
                }
                Txt("Tanggal fixture ${session.day} · 18.00 WIB", 11, color = Color(0xFF4F6255))
            }
        }
        QaCard("Parameter Tidur & Terjaga") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    QaTime("Jam Mulai Tidur", draft.sleepText ?: draft.sleep.toString(), "qa-sleep") { session.draft = draft.copy(sleepText = it) }
                    calculation.errors[QaField.SLEEP]?.let { Txt(it, 12, color = Color(0xFF9A2D22)) }
                }
                Column(Modifier.weight(1f)) {
                    QaTime("Jam Bangun", draft.wakeText ?: draft.wake.toString(), "qa-wake") { session.draft = draft.copy(wakeText = it) }
                    calculation.errors[QaField.WAKE]?.let { Txt(it, 12, color = Color(0xFF9A2D22)) }
                }
            }
        }
        QaCard("Parameter Aktivitas") {
            QaDurationField("Total Berkendara (24 Jam)", draft.ride, "qa-ride", calculation.errors[QaField.RIDE]) { session.draft = draft.copy(ride = it) }
            QaDurationField("Di Cuaca Panas", draft.hot, "qa-hot", calculation.errors[QaField.HOT]) { session.draft = draft.copy(hot = it) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Total Istirahat", 14, modifier = Modifier.weight(1f))
                OutlinedTextField(draft.rest, { session.draft = draft.copy(rest = it) }, Modifier.width(88.dp).testTag("qa-rest"),
                    singleLine = true, shape = RoundedCornerShape(10.dp), isError = QaField.REST in calculation.errors)
                Txt("menit", 13)
            }
            calculation.errors[QaField.REST]?.let { Txt(it, 12, color = Color(0xFF9A2D22)) }
        }
        QaCard("Konteks & Jam Rawan") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Jam Rawan (WIB)", 14, modifier = Modifier.weight(1f))
                Box {
                    OutlinedButton(onClick = { clockMenu = true }, modifier = Modifier.testTag("qa-clock"), shape = RoundedCornerShape(12.dp)) { Txt(draft.clock.label, 13, true) }
                    DropdownMenu(clockMenu, { clockMenu = false }) {
                        QaClock.entries.forEach { clock -> DropdownMenuItem(text = { Txt(clock.label) }, onClick = { session.draft = draft.copy(clock = clock); clockMenu = false }) }
                    }
                }
            }
        }
        Button(onClick = { if (session.apply()) close() }, enabled = calculation.result != null,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22B55E), contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("qa-apply")) {
            Txt("Terapkan ke aplikasi", 15, true, if (calculation.result != null) Color.White else Color(0xFF465A4C))
        }
        TextButton(onClick = session::resetDraft, modifier = Modifier.fillMaxWidth().testTag("qa-reset")) { Txt("Reset ke Data Default", 14, true, Color(0xFF4F6255)) }
    }
}
private fun qaPoints(value: Double) = String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1f", value)
@Composable private fun QaCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, Color(0xFFD7E4D9)), shadowElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Txt(title, 18, true); content() }
    }
}
@Composable private fun QaTime(label: String, text: String, tag: String, change: (String) -> Unit) {
    val parsed = runCatching { LocalTime.parse(text.replace('.', ':')) }.getOrNull()
    Txt(label, 13, color = Color(0xFF4F6255))
    Gap(4)
    OutlinedTextField(text, change, Modifier.fillMaxWidth().testTag(tag), singleLine = true, shape = RoundedCornerShape(10.dp), isError = parsed == null)
}
@Composable private fun QaDurationField(label: String, value: QaDuration, tag: String, error: String?, change: (QaDuration) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(label, 14, modifier = Modifier.weight(1f))
        OutlinedTextField(value.hours, { change(value.copy(hours = it)) }, Modifier.width(58.dp).testTag("$tag-hours"), singleLine = true, shape = RoundedCornerShape(10.dp), isError = error != null)
        Txt("jam", 12)
        OutlinedTextField(value.minutes, { change(value.copy(minutes = it)) }, Modifier.width(58.dp).testTag("$tag-minutes"), singleLine = true, shape = RoundedCornerShape(10.dp), isError = error != null)
        Txt("mnt", 12)
    }
    if (error != null) Txt(error, 12, color = Color(0xFF9A2D22))
}
