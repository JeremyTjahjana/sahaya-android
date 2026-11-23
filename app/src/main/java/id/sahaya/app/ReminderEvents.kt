package id.sahaya.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class ReminderKind(val title: String, val question: String) {
    Work("Waktunya pertimbangkan istirahat", "Mau istirahat atau lanjut bekerja?"),
    Stop("Sudah berhenti 10 menit", "Ini tempat istirahat? Bagikan tempatnya jika bukan lokasi pribadi atau pelanggan.");
}

internal data class ReminderEvent(
    val kind: ReminderKind,
    val simulated: Boolean,
    val durationMillis: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val id: String = UUID.randomUUID().toString(),
) {
    // Each kind/source owns a system notification slot; exact event ID guards against stale taps.
    val slot get() = 81 + (if (kind == ReminderKind.Stop) 1 else 0) + (if (simulated) 2 else 0)
    val title get() = if (simulated) "Simulasi · ${kind.title}" else kind.title
}

/** Dispatch from the main thread (Activity lifecycle, GPS listener, or simulation scope). */
internal object ReminderEvents {
    const val WORK_THRESHOLD_MILLIS = TRIP_REST_MS
    const val ACTION_OPEN_REMINDER = "id.sahaya.app.OPEN_REMINDER"
    const val EXTRA_REMINDER_ID = "id.sahaya.app.REMINDER_ID"
    private const val CHANNEL = "driver_check_ins"
    private var foreground = false
    private val posted = mutableSetOf<String>()
    private val events = MutableStateFlow<List<ReminderEvent>>(emptyList())
    val pending = events.asStateFlow()

    fun setForeground(context: Context, foreground: Boolean) {
        this.foreground = foreground
        if (!foreground) events.value.forEach { post(context, it) }
    }

    /** Returns true only for an existing in-app reminder; no coordinates are taken from the intent. */
    fun handleTap(context: Context, intent: Intent?): Boolean {
        if (intent?.action != ACTION_OPEN_REMINDER) return false
        val item = events.value.firstOrNull { it.id == intent.getStringExtra(EXTRA_REMINDER_ID) } ?: return false
        events.value = listOf(item) + events.value.filterNot { it.id == item.id }
        notificationManager(context).cancel(item.slot)
        return true
    }

    fun offerTrip(context: Context, shift: Long, durationMillis: Long) {
        enqueue(context, ReminderEvent(ReminderKind.Work,false,durationMillis,id="trip:$shift"))
    }
    fun reconcileTrips(context: Context, ids: Set<String>) = remove(context) { !it.simulated && it.kind==ReminderKind.Work && it.id !in ids }
    fun clearReal(context: Context) = remove(context) { !it.simulated }
    fun onRealWork(context: Context, durationMillis: Long) = onWork(context, durationMillis, false)
    fun onRealStop(context: Context, lat: Double, lon: Double, durationMillis: Long) =
        onStop(context, lat, lon, durationMillis, false)

    fun clearRealStop(context: Context) = remove(context) { !it.simulated && it.kind == ReminderKind.Stop }
    fun clearSimulatedStop(context: Context) = remove(context) { it.simulated && it.kind == ReminderKind.Stop }
    fun clearSimulated(context: Context) = remove(context) { it.simulated }
    fun dismiss(context: Context, id: String) {
        if (id.startsWith("trip:")) TripNotices.acknowledge(context,id)
        remove(context) { it.id==id }
    }

    fun onSimulatedWork(context: Context, durationMillis: Long) {
        if (DevSimulation.isAvailable(context)) onWork(context, durationMillis, true)
    }

    fun onSimulatedStop(context: Context, lat: Double, lon: Double, durationMillis: Long) {
        if (DevSimulation.isAvailable(context)) onStop(context, lat, lon, durationMillis, true)
    }

    private fun onWork(context: Context, durationMillis: Long, simulated: Boolean) {
        if (durationMillis >= WORK_THRESHOLD_MILLIS) {
            enqueue(context, ReminderEvent(ReminderKind.Work, simulated, durationMillis))
        }
    }

    private fun onStop(context: Context, lat: Double, lon: Double, durationMillis: Long, simulated: Boolean) {
        if (durationMillis >= SIM_STOP_MILLIS && lat in -90.0..90.0 && lon in -180.0..180.0) {
            enqueue(context, ReminderEvent(ReminderKind.Stop, simulated, durationMillis, lat, lon))
        }
    }

    private fun enqueue(context: Context, item: ReminderEvent) {
        if (events.value.any { it.slot == item.slot }) return
        events.value += item
        if (!foreground) post(context, item)
    }

    private fun remove(context: Context, predicate: (ReminderEvent) -> Boolean) {
        val removed = events.value.filter(predicate)
        if (removed.isEmpty()) return
        events.value = events.value.filterNot(predicate)
        val manager = notificationManager(context)
        removed.forEach { posted.remove(it.id); manager.cancel(it.slot) }
    }

    private fun notificationManager(context: Context) = context.getSystemService(NotificationManager::class.java)

    private fun post(context: Context, item: ReminderEvent) {
        if (item.id in posted || !context.canNotify()) return
        val manager = notificationManager(context)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Pengingat perjalanan", NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val open = PendingIntent.getActivity(context, item.slot,
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_REMINDER)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_REMINDER_ID, item.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        val text = "${durationClock(item.durationMillis)} · ${item.kind.question}"
        try {
            manager.notify(item.slot, Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.sahaya_mark)
                .setContentTitle(item.title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build())
            posted += item.id
        } catch (_: SecurityException) {
            // Permission can be revoked between the check and notify; the in-app prompt remains.
        }
    }
}

/** Place above bottom navigation. Contributions are handed to the host only after a tap. */
@Composable
internal fun ReminderStrip(onPlaces: ()->Unit, onPause: ()->Unit, onContribute: (lat: Double, lon: Double, sim: Boolean) -> Unit) {
    val context = LocalContext.current
    val pending by ReminderEvents.pending.collectAsState()
    val item = pending.firstOrNull() ?: return
    val dismiss = { ReminderEvents.dismiss(context, item.id) }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(if (item.kind == ReminderKind.Work) R.drawable.v3_rest else R.drawable.v3_area),
                contentDescription = null, modifier = Modifier.size(64.dp))
            Text(item.title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Text(durationClock(item.durationMillis), style = MaterialTheme.typography.labelLarge)
            Text(item.kind.question, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            if (item.kind == ReminderKind.Work) TextButton(onClick={ dismiss(); onPlaces() }) { Text("Lihat tempat") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(dismiss, modifier = Modifier.weight(1f)) {
                    Text(if (item.kind == ReminderKind.Work) "Lanjut bekerja" else "Lewati", textAlign = TextAlign.Center)
                }
                Button(onClick = {
                    dismiss()
                    if (item.kind == ReminderKind.Work) onPause()
                    if (item.kind == ReminderKind.Stop && item.latitude != null && item.longitude != null) {
                        onContribute(item.latitude, item.longitude, item.simulated)
                    }
                }, modifier = Modifier.weight(1f)) {
                    Text(if (item.kind == ReminderKind.Work) "Saya mau istirahat" else "Bagikan tempat", textAlign = TextAlign.Center)
                }
            }
        }
    }
}
