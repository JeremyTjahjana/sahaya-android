package id.sahaya.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal const val SIM_STOP_MILLIS = 10 * 60_000L
internal const val WORK_REMINDER_MILLIS = 2 * 60 * 60_000L

internal fun durationClock(millis: Long): String {
    val seconds = millis / 1_000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3_600, seconds / 60 % 60, seconds % 60)
}

internal data class SimulationState(
    val enabled: Boolean = false,
    val latitude: Double = -6.5971,
    val longitude: Double = 106.8060,
    val moving: Boolean = false,
    val stoppedAtMs: Long? = null,
    val stoppedMs: Long = 0,
    val workMs: Long = 0,
    val workThresholdMs: Long = WORK_REMINDER_MILLIS,
    private val skippedStopMs: Long = 0,
) {
    val workDue get() = enabled && workMs >= workThresholdMs
    val stopDue get() = enabled && stoppedMs >= SIM_STOP_MILLIS

    fun move(east: Float, north: Float): SimulationState {
        if (!enabled || !east.isFinite() || !north.isFinite() || (east == 0f && north == 0f)) return this
        return copy(
            latitude = (latitude + north * 0.00006).coerceIn(-6.62, -6.57),
            longitude = (longitude + east * 0.00006).coerceIn(106.78, 106.83),
            moving = true, stoppedAtMs = null, stoppedMs = 0, skippedStopMs = 0,
        )
    }

    fun release(nowMs: Long): SimulationState =
        if (enabled && moving) copy(moving = false, stoppedAtMs = nowMs) else this

    fun tick(nowMs: Long): SimulationState = if (enabled && stoppedAtMs != null) {
        copy(stoppedMs = ((nowMs - stoppedAtMs).coerceAtLeast(0) + skippedStopMs).coerceAtMost(SIM_STOP_MILLIS))
    } else this

    fun advanceStop(millis: Long, nowMs: Long): SimulationState =
        if (enabled && stoppedAtMs != null && millis > 0) {
            copy(skippedStopMs = (skippedStopMs + millis.coerceAtMost(SIM_STOP_MILLIS)).coerceAtMost(SIM_STOP_MILLIS)).tick(nowMs)
        } else this

    fun prepareStopDemo(nowMs: Long): SimulationState =
        if (enabled && stoppedAtMs != null && !tick(nowMs).stopDue) {
            copy(stoppedAtMs = nowMs, skippedStopMs = SIM_STOP_MILLIS - 5_000).tick(nowMs)
        } else tick(nowMs)

    fun advanceWork(millis: Long): SimulationState =
        if (enabled && millis > 0) copy(workMs = workMs + millis) else this
}

/** Main-thread controls. Never reads or writes real GPS or preferences. */
internal object DevSimulation {
    private val mutableState = MutableStateFlow(SimulationState())
    val state = mutableState.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var pendingWork: Job? = null

    fun isAvailable(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    fun setEnabled(context: Context, enabled: Boolean) {
        if (!isAvailable(context) || state.value.enabled == enabled) return
        ticker?.cancel()
        pendingWork?.cancel()
        ReminderEvents.clearSimulated(context)
        mutableState.value = SimulationState(enabled = enabled)
        if (!enabled) return
        val app = context.applicationContext
        // Deliberately process-local: enough to test with Home, not force-stop or device sleep.
        ticker = scope.launch {
            while (true) {
                delay(250)
                update(app) { it.tick(SystemClock.elapsedRealtime()) }
            }
        }
    }

    fun move(context: Context, east: Float, north: Float) = update(context) { it.move(east, north) }
    fun release(context: Context) = update(context) { it.release(SystemClock.elapsedRealtime()) }
    fun advanceWork(context: Context, millis: Long) = update(context) { it.advanceWork(millis) }
    fun advanceStop(context: Context, millis: Long) = update(context) { it.advanceStop(millis, SystemClock.elapsedRealtime()) }
    fun prepareStopDemo(context: Context) = update(context) { it.prepareStopDemo(SystemClock.elapsedRealtime()) }

    fun triggerWorkInFiveSeconds(context: Context) {
        if (!isAvailable(context) || !state.value.enabled || state.value.workDue) return
        pendingWork?.cancel()
        val app = context.applicationContext
        pendingWork = scope.launch {
            delay(5_000)
            update(app) { it.advanceWork(it.workThresholdMs - it.workMs) }
        }
    }

    private fun update(context: Context, change: (SimulationState) -> SimulationState) {
        if (!isAvailable(context) || !state.value.enabled) return
        val before = state.value
        val after = change(before)
        if (before == after) return
        mutableState.value = after
        if (!before.moving && after.moving) ReminderEvents.clearSimulatedStop(context)
        if (!before.workDue && after.workDue) ReminderEvents.onSimulatedWork(context, after.workMs)
        if (!before.stopDue && after.stopDue) {
            ReminderEvents.onSimulatedStop(context, after.latitude, after.longitude, after.stoppedMs)
        }
    }
}

@Composable
internal fun DevTools(onClose: () -> Unit) {
    val context = LocalContext.current
    if (!DevSimulation.isAvailable(context)) return
    val sim by DevSimulation.state.collectAsState()
    var canNotify by remember { mutableStateOf(context.canNotify()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = context.canNotify()
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        canNotify = context.canNotify()
    }

    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Simulasi debug", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Switch(sim.enabled, { DevSimulation.setEnabled(context, it) },
                        modifier = Modifier.semantics { contentDescription = "Aktifkan simulasi" })
                }
                Text("Tidak memakai GPS asli atau menyimpan riwayat kerja.")
                if (!canNotify) TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                            Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        settings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                }) { Text("Izinkan notifikasi Android") }
                if (sim.enabled) {
                    Text("Peta ilustrasi · Bogor")
                    val palette = MaterialTheme.colorScheme
                    Canvas(Modifier.fillMaxWidth().height(80.dp).background(palette.surfaceVariant)) {
                        for (i in 1..4) {
                            val x = i * size.width / 5
                            val y = i * size.height / 5
                            drawLine(palette.outlineVariant, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                            drawLine(palette.outlineVariant, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                        }
                        val x = ((sim.longitude - 106.78) / 0.05).toFloat().coerceIn(0.04f, 0.96f)
                        val y = ((-6.57 - sim.latitude) / 0.05).toFloat().coerceIn(0.1f, 0.9f)
                        drawCircle(palette.primary, 6.dp.toPx(), Offset(x * size.width, y * size.height))
                    }
                    Text(when {
                        sim.moving -> "Bergerak"
                        sim.stoppedAtMs == null -> "Belum bergerak"
                        else -> "Berhenti · ${durationClock(sim.stoppedMs)} / 00:10:00"
                    })
                    SimulationJoystick(Modifier.align(Alignment.CenterHorizontally))
                    Text("Geser joystick, lalu lepas untuk mulai menghitung waktu berhenti.")
                    val canSkip = sim.stoppedAtMs != null && !sim.stopDue
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ DevSimulation.advanceStop(context, 300_000) }, enabled = canSkip,
                            modifier = Modifier.weight(1f)) { Text("Berhenti +5 mnt") }
                        OutlinedButton({ DevSimulation.prepareStopDemo(context) }, enabled = canSkip,
                            modifier = Modifier.weight(1f)) { Text("Atur ke 9:55") }
                    }
                    Text("Kerja · ${durationClock(sim.workMs)} / ${durationClock(sim.workThresholdMs)}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ DevSimulation.advanceWork(context, 1_800_000) },
                            modifier = Modifier.weight(1f)) { Text("Kerja +30 mnt") }
                        OutlinedButton({ DevSimulation.advanceWork(context, 3_600_000) },
                            modifier = Modifier.weight(1f)) { Text("Kerja +1 jam") }
                    }
                    OutlinedButton({ DevSimulation.triggerWorkInFiveSeconds(context) }, enabled = !sim.workDue) {
                        Text("Uji pengingat kerja dalam 5 dtk")
                    }
                    Text("Tekan Home sebelum pengingat muncul untuk menguji notifikasi. Tidak berjalan setelah aplikasi dihentikan.",
                        style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClose, Modifier.align(Alignment.End)) { Text("Tutup") }
            }
        }
    }
}

@Composable
private fun SimulationJoystick(modifier: Modifier) {
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme
    var axis by remember { mutableStateOf(Offset.Zero) }
    val release = {
        axis = Offset.Zero
        DevSimulation.release(context)
    }
    DisposableEffect(context) { onDispose { release() } }
    val steering = axis != Offset.Zero
    LaunchedEffect(context, steering) {
        while (steering) {
            DevSimulation.move(context, axis.x, -axis.y)
            delay(100)
        }
    }
    Canvas(modifier.size(104.dp).semantics {
        contentDescription = "Joystick simulasi"
        customActions = listOf("Utara" to Offset(0f, 1f), "Selatan" to Offset(0f, -1f),
            "Timur" to Offset(1f, 0f), "Barat" to Offset(-1f, 0f)).map { (label, delta) ->
            CustomAccessibilityAction(label) {
                DevSimulation.move(context, delta.x, delta.y)
                DevSimulation.release(context)
                true
            }
        }
    }.pointerInput(context) {
        detectDragGestures(onDragEnd = release, onDragCancel = release) { change, _ ->
            change.consume()
            val delta = change.position - Offset(size.width / 2f, size.height / 2f)
            val radius = minOf(size.width, size.height) * 0.32f
            val wasCentered = axis == Offset.Zero
            axis = if (delta.getDistance() < radius / 5) Offset.Zero else delta / maxOf(radius, delta.getDistance())
            if (wasCentered && axis != Offset.Zero) DevSimulation.move(context, axis.x, -axis.y)
        }
    }) {
        drawCircle(palette.secondaryContainer)
        drawCircle(palette.primary, size.minDimension * 0.17f, center + axis * (size.minDimension * 0.32f))
    }
}
