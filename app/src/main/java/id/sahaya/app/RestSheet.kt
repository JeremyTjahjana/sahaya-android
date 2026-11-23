package id.sahaya.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun RestSheet(
    item: ReminderEvent,
    suggestions: List<PlaceDistance>,
    choose: (PlaceDistance) -> Unit,
    openMap: () -> Unit,
    pause: () -> Unit,
    close: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Txt(if (item.simulated) "Simulasi · Saatnya rehat" else "Saatnya rehat", 24, true)
            Gap(6)
            Txt("Tempat rehat terdekat", 15, true)
            if (suggestions.isEmpty()) Txt("Belum ada saran tempat.", 13)
            if (suggestions.any { it.google != null }) Txt("Google Maps", 12)
            suggestions.forEach { place ->
                TextButton(onClick = { close(); choose(place) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Txt(place.place.name, 14, true, modifier = Modifier.weight(1f), max = 2)
                        Txt(distanceLabel(place.meters), 13)
                    }
                }
            }
            TextButton(onClick = { close(); openMap() }) { Txt("Lihat di peta", 13, true) }
            if (!item.simulated) Button(onClick = { close(); pause() }, modifier = Modifier.fillMaxWidth()) { Txt("Mulai istirahat", 14, true) }
            TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Txt(if (item.simulated) "Tutup" else "Lanjut bekerja", 14) }
        }
    }
}
