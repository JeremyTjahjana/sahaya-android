package id.sahaya.app
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
internal val demoRecords: List<PlaceExtra> = emptyList()
internal val demoPlaces: List<BogorPlace> = emptyList()
internal object DevSimulation {
    val state=MutableStateFlow(SimulationState())
    fun isAvailable(context: Context)=false
    fun handleTap(context: Context,intent: Intent?)=false
}
@Composable internal fun DevTools(onClose: ()->Unit) {}
@Composable internal fun DevNoticePreview() {}
@Composable internal fun SimulationMap(position: Pair<Double,Double>,places: List<PlaceDistance>,onClick: (PlaceDistance)->Unit,modifier: Modifier) {}

@Composable internal fun DevSetting(onOpen: ()->Unit) {}
