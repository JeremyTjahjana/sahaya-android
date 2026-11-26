package id.sahaya.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val OnboardingFog = Color(0xFFF4F7F4)
internal val OnboardingMint = Color(0xFFD0F1DC)
internal val OnboardingGreen = Color(0xFF176241)

@Composable
internal fun RedesignedOnboarding(
    step: Int, profile: ProfileDraft, onProfile: (ProfileDraft) -> Unit, allowLocationUses: () -> Unit,
    onBack: () -> Unit, onNext: () -> Unit, onFinish: (HomeLocation?, EmergencyContact?) -> Unit,
) {
    var locationChosen by rememberSaveable { mutableStateOf(false) }
    var pendingHome by remember { mutableStateOf<HomeLocation?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    when (step) {
        3 -> OnboardingPermissions(locationChosen, {
            locationChosen = true
            allowLocationUses()
        }, onBack, onNext)
        4 -> GoogleHomeAddressScreen(onBack, { home ->
            pendingHome = home
            onNext()
        }, stepNumber = 5, totalSteps = 6)
        5 -> EmergencyContactOnboardingStep(
            initial = remember { EmergencyContactStore.read(context) },
            onBack = onBack,
            onFinish = { contact -> onFinish(pendingHome, contact) },
        )
        else -> IntroStep(step, profile, onProfile, onBack, onNext)
    }
}

@Composable
internal fun OnboardingProgress(step: Int, onBack: (() -> Unit)?, modifier: Modifier = Modifier, totalSteps: Int = 6) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            if (onBack == null) Txt("Sahaya", 15, true)
            else TextButton(onClick = onBack, contentPadding = PaddingValues(end = 12.dp)) { Txt("‹  Kembali", 14, true) }
            Txt("Langkah $step/$totalSteps", 13)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(totalSteps) { index ->
                Spacer(Modifier.weight(1f).height(5.dp).background(
                    if (index < step) OnboardingGreen else Color(0xFFD4DFD7), RoundedCornerShape(3.dp)))
            }
        }
    }
}

@Composable
internal fun OnboardingActions(label: String, next: () -> Unit, skip: (() -> Unit)? = null, enabled: Boolean = true) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Button(onClick = next, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22B55E), contentColor = Color.White),
            shape = RoundedCornerShape(14.dp)) { Txt(label, 15, true, color = if (enabled) Color.White else Color(0xFF465A4C)) }
        if (skip != null) TextButton(onClick = skip) { Txt("Lewati dulu", 13, true, OnboardingGreen) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntroStep(step: Int, p: ProfileDraft, put: (ProfileDraft) -> Unit, back: () -> Unit, next: () -> Unit) {
    val dayLabels = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
    val emptySchedule = p.days == 0 && p.start.isBlank() && p.end.isBlank()
    Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 20.dp)) {
        OnboardingProgress(step + 1, back.takeIf { step > 0 })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Gap(4)
            Box(Modifier.fillMaxWidth().height(140.dp).background(OnboardingMint, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
                Art(when (step) { 0 -> R.drawable.v3_welcome; 1 -> R.drawable.v3_name; else -> R.drawable.v3_schedule }, Modifier.size(130.dp))
            }
            when (step) {
                0 -> {
                    Txt("Selamat datang di Sahaya", 25, true)
                    Txt("Teman baik di perjalanan kerja. Kenali area dan ritme kerjamu saat narik.")
                }
                1 -> {
                    Txt("Nama dan usia", 25, true)
                    OutlinedTextField(p.name, { put(p.copy(name = it.take(24))) }, Modifier.fillMaxWidth(), label = { Txt("Nama panggilan") }, singleLine = true)
                    Txt("Kelompok usia", 14, true)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("18–24 tahun", "25–35 tahun", "36 tahun ke atas").forEachIndexed { index, label ->
                            FilterChip(p.age == index, { put(p.copy(age = if (p.age == index) -1 else index)) }, { Txt(label, 12) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                2 -> {
                    Txt("Kapan biasanya narik?", 25, true)
                    Txt("Jadwal ini hanya untuk pengingat.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        dayLabels.forEachIndexed { index, label ->
                            val bit = 1 shl index
                            FilterChip(p.days and bit != 0, { put(p.copy(days = p.days xor bit)) }, { Txt(label, 12) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimePickerField("Mulai", p.start, { put(p.copy(start = it)) }, Modifier.weight(1f), separator = ':')
                        TimePickerField("Selesai", p.end, { put(p.copy(end = it)) }, Modifier.weight(1f), separator = ':')
                    }
                    if (!emptySchedule && !p.canAdvance(6)) Txt("Pilih hari dan jam mulai serta selesai yang berbeda.", 12)
                }
            }
            Gap(8)
        }
        val irregular: (() -> Unit)? = if (step == 2) ({ put(p.copy(days = 0, start = "", end = "")); next() }) else null
        OnboardingActions(if (step == 0) "Kenalan dulu" else "Lanjut", next,
            enabled = when (step) { 1 -> p.name.isNotBlank(); 2 -> emptySchedule || p.canAdvance(6); else -> true })
        if (irregular != null) {
            TextButton(onClick = irregular, modifier = Modifier.align(Alignment.CenterHorizontally)) { Txt("Tidak menentu", 13, true, OnboardingGreen) }
        } else Gap(10)
    }
}
