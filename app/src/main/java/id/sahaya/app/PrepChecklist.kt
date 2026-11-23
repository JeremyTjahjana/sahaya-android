package id.sahaya.app

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.time.Instant

@Composable internal fun PrepChecklist(prefs: SharedPreferences,onClose: ()->Unit) {
    val context=LocalContext.current
    val now=Instant.now()
    val schedule=runCatching { prefs.profile().workSchedule() }.getOrNull()
    val shift=schedule?.windowAt(now) ?: schedule?.let { nextPrepShift(it,now) }
    val text=shift?.let { prepText(prepAdvice(it,now,WeatherRepository.snapshot(context)?.second.orEmpty())) }
        ?: "Atur jadwal kerja untuk melihat persiapan shift. Siapkan helm, cek kendaraan dan bawa air minum."
    AlertDialog(onDismissRequest=onClose,title={Txt("Persiapan shift",19,true)},text={Column { Txt(text,13); Gap(8); Txt("Membuka persiapan tidak menyalakan GPS.",11) }},confirmButton={TextButton(onClick=onClose){Txt("Tutup",13,true)}})
}
