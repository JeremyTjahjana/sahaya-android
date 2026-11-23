package id.sahaya.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

@Composable internal fun SimulationMap(position: Pair<Double,Double>,places: List<PlaceDistance>,onClick: (PlaceDistance)->Unit,modifier: Modifier) {
    Column(modifier) {
        Txt("Simulasi · Peta lokal tanpa Google/GPS asli",12,true)
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            fun point(lat: Double,lon: Double)=Offset(((lon-106.78)/.05).toFloat()*size.width,((-6.57-lat)/.05).toFloat()*size.height)
            places.forEach { drawCircle(Color(0xFF11663B),5.dp.toPx(),point(it.place.latitude,it.place.longitude)) }
            drawCircle(Color(0xFFDA692A),8.dp.toPx(),point(position.first,position.second))
        }
        places.take(3).forEach { TextButton(onClick={onClick(it)}) { Txt(it.place.name,11) } }
    }
}
@Composable internal fun DevNoticePreview() {
    val text by DevSimulation.preview.collectAsState()
    text?.let { AlertDialog(onDismissRequest={DevSimulation.preview.value=null},title={Txt("Simulasi",18,true)},text={Txt(it)},confirmButton={TextButton(onClick={DevSimulation.preview.value=null}){Txt("Tutup")}}) }
}
