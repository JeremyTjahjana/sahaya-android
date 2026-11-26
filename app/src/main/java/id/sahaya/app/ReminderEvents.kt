package id.sahaya.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class ReminderKind(val title: String, val messages: List<String>) {
    Work("⚠️ Bahaya Kelelahan!", listOf(
        "Sudah berkendara lebih dari 3 jam tanpa istirahat. Menepi di tempat aman dan rehat sebentar.",
        "Sudah lebih dari 3 jam berkendara nonstop. Pilih tempat istirahat terdekat sebelum melanjutkan perjalanan.",
    )),
    Stop("🛋️ Apakah Anda sedang beristirahat?", listOf(
        "Sahaya mendeteksi Anda tidak keluar atau berpindah lokasi selama 10 menit terakhir. Catat waktu ini sebagai istirahat agar skor lelahmu berkurang?",
    )),
}

internal data class ReminderEvent(
    val kind: ReminderKind,
    val simulated: Boolean,
    val durationMillis: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val id: String = UUID.randomUUID().toString(),
    val expiresAt: Long? = null,
) {
    // Each kind/source owns a system notification slot; exact event ID guards against stale taps.
    val slot get() = 81 + (if (kind == ReminderKind.Stop) 1 else 0) + (if (simulated) 2 else 0)
    val title get() = if (simulated) "Simulasi · ${kind.title}" else kind.title
}

internal fun isNearKnownFoodPlace(lat: Double, lon: Double, places: List<PlaceDistance>, radiusMeters: Float = 100f): Boolean {
    val result = FloatArray(1)
    return places.any { item ->
        item.place.category in listOf(PlaceCategory.Food, PlaceCategory.Coffee, PlaceCategory.Shop) && run {
            Location.distanceBetween(lat, lon, item.place.latitude, item.place.longitude, result)
            result[0] <= radiusMeters
        }
    }
}

/** Dispatch from the main thread (Activity lifecycle, GPS listener, or simulation scope). */
internal object ReminderEvents {
    const val WORK_THRESHOLD_MILLIS = TRIP_REST_MS
    const val ACTION_OPEN_REMINDER = "id.sahaya.app.OPEN_REMINDER"
    const val ACTION_MARK_STOP = "id.sahaya.app.MARK_STOP"
    const val ACTION_DISMISS_STOP = "id.sahaya.app.DISMISS_STOP"
    const val EXTRA_REMINDER_ID = "id.sahaya.app.REMINDER_ID"
    private const val CHANNEL = "driver_check_ins"
    private const val STOP_EXPIRY_MILLIS = 30 * 60_000L
    private val main = Handler(Looper.getMainLooper())
    private var foreground = false
    private val posted = mutableSetOf<String>()
    private val events = MutableStateFlow<List<ReminderEvent>>(emptyList())
    val pending = events.asStateFlow()

    fun setForeground(context: Context, foreground: Boolean) {
        this.foreground = foreground
        val now = SystemClock.elapsedRealtime()
        remove(context) { it.expiresAt?.let { expiry -> expiry <= now } == true }
        if (!foreground) events.value.forEach { post(context, it) }
    }

    fun handleTap(context: Context, intent: Intent?): Boolean {
        if (intent?.action != ACTION_OPEN_REMINDER) return false
        val item = events.value.firstOrNull { it.kind == ReminderKind.Work && it.id == intent.getStringExtra(EXTRA_REMINDER_ID) } ?: return false
        events.value = listOf(item) + events.value.filterNot { it.id == item.id }
        notificationManager(context).cancel(item.slot)
        return true
    }

    /** A notification can consume only a live offer. Never read coordinates from an Intent. */
    fun takeStopContribution(context: Context, intent: Intent): ReminderEvent? =
        intent.takeIf { it.action == ACTION_MARK_STOP }?.getStringExtra(EXTRA_REMINDER_ID)
            ?.let { takeStopContribution(context, it) }

    fun takeStopContribution(context: Context, id: String): ReminderEvent? {
        val item = events.value.firstOrNull { it.kind == ReminderKind.Stop && it.id == id } ?: return null
        dismissStop(context, id)
        return item.takeIf {
            SystemClock.elapsedRealtime() < (it.expiresAt ?: 0) && stopAllowed(context, it.simulated)
        }
    }

    fun dismissStop(context: Context, id: String) = remove(context) { it.kind == ReminderKind.Stop && it.id == id }

    fun offerTrip(context: Context, shift: Long, durationMillis: Long) {
        val item = ReminderEvent(ReminderKind.Work, false, durationMillis, id = "trip:$shift")
        enqueue(context, item)
        post(context, item)
    }

    fun triggerTestWork(context: Context, durationMillis: Long = TRIP_REST_MS + 138_000L) {
        remove(context) { it.kind == ReminderKind.Work && it.simulated }
        val item = ReminderEvent(ReminderKind.Work, true, durationMillis.coerceAtLeast(TRIP_REST_MS))
        enqueue(context, item)
        post(context, item)
    }
    fun reconcileTrips(context: Context, ids: Set<String>) = remove(context) { !it.simulated && it.kind == ReminderKind.Work && it.id !in ids }
    fun clearReal(context: Context) = remove(context) { !it.simulated }
    fun onRealStop(context: Context, lat: Double, lon: Double, durationMillis: Long) =
        onStop(context, lat, lon, durationMillis, false)

    fun triggerTestStop(context: Context, lat: Double, lon: Double) =
        onStop(context, lat, lon, STOP_MILLIS, true)

    fun clearRealStop(context: Context) = remove(context) { !it.simulated && it.kind == ReminderKind.Stop }
    fun onStopMovement(context: Context, simulated: Boolean) = remove(context) {
        // Once notified, keep the original point for the notification tap, not the later GPS fix.
        it.kind == ReminderKind.Stop && it.simulated == simulated && it.id !in posted
    }
    fun clearSimulated(context: Context) = remove(context) { it.simulated }
    fun dismiss(context: Context, id: String) {
        if (id.startsWith("trip:")) TripNotices.acknowledge(context, id)
        remove(context) { it.id == id }
    }

    private fun onStop(context: Context, lat: Double, lon: Double, durationMillis: Long, simulated: Boolean) {
        if (durationMillis < STOP_MILLIS || lat !in -90.0..90.0 || lon !in -180.0..180.0 ||
            !stopAllowed(context, simulated)) return
        remove(context) { it.kind == ReminderKind.Stop && it.simulated == simulated }
        val item = ReminderEvent(ReminderKind.Stop, simulated, durationMillis, lat, lon,
            expiresAt = SystemClock.elapsedRealtime() + STOP_EXPIRY_MILLIS)
        enqueue(context, item)
        val app = context.applicationContext
        val id = item.id
        main.postDelayed({ dismissStop(app, id) }, STOP_EXPIRY_MILLIS)
    }

    private fun stopAllowed(context: Context, simulated: Boolean): Boolean =
        if (simulated) true
        else context.getSharedPreferences("work", Context.MODE_PRIVATE).trackingAllowed()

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
        val remaining = item.expiresAt?.minus(SystemClock.elapsedRealtime())
        if (remaining != null && (remaining <= 0 || !stopAllowed(context, item.simulated))) return
        val manager = notificationManager(context)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Pengingat perjalanan", NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val open = PendingIntent.getActivity(context, item.slot,
            Intent(context, MainActivity::class.java).setAction(if (item.kind == ReminderKind.Stop) ACTION_MARK_STOP else ACTION_OPEN_REMINDER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_REMINDER_ID, item.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        val text = "${durationClock(item.durationMillis)} · ${item.kind.messages.random()}"
        val notice = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.sahaya_notification)
            .setContentTitle(item.title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
        if (remaining != null) {
            val notRest = PendingIntent.getBroadcast(context, item.slot,
                Intent(context, StopDismissReceiver::class.java).setAction(ACTION_DISMISS_STOP).putExtra(EXTRA_REMINDER_ID, item.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
            notice.setTimeoutAfter(remaining).setDeleteIntent(notRest)
                .addAction(Notification.Action.Builder(null, "Ya, sedang istirahat", open).build())
                .addAction(Notification.Action.Builder(null, "Tidak", notRest).build())
        }
        try {
            manager.notify(item.slot, notice.build())
            posted += item.id
        } catch (_: SecurityException) {
            // Permission can be revoked between the check and notify; the in-app prompt remains.
        }
    }
}

internal class StopDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderEvents.ACTION_DISMISS_STOP) return
        intent.getStringExtra(ReminderEvents.EXTRA_REMINDER_ID)?.let { ReminderEvents.dismissStop(context, it) }
    }
}

/** Place above bottom navigation. Contributions are handed to the host only after a tap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderStrip(
    onPlaces: () -> Unit,
    suggestions: List<PlaceDistance>,
    nearbyPlaces: List<PlaceDistance> = suggestions,
    origin: Location? = null,
    extras: PlaceExtrasStore? = null,
    onChoose: (PlaceDistance) -> Unit,
    onPause: () -> Unit,
    onContribute: (lat: Double, lon: Double, sim: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val pending by ReminderEvents.pending.collectAsState()
    var askPlaceContribution by remember { mutableStateOf<Triple<Double, Double, Boolean>?>(null) }

    askPlaceContribution?.let { (lat, lon, simulated) ->
        ModalBottomSheet(
            onDismissRequest = { askPlaceContribution = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color.White,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(color = OnboardingMint, shape = CircleShape) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NavGlyph(3, OnboardingGreen)
                        Txt("Tempat istirahat baru", 13, true, OnboardingGreen)
                    }
                }
                Txt("Bantu kami mengenal tempat ini", 22, true)
                Txt(
                    "Lokasi ini belum terdaftar sebagai tempat makan atau istirahat di sekitar. Tambahkan agar bermanfaat untuk pengemudi lain?",
                    14,
                    color = Color(0xFF4F6255),
                )
                Spacer(Modifier.size(4.dp))
                Button(
                    onClick = {
                        askPlaceContribution = null
                        onContribute(lat, lon, simulated)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF28B463), contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                ) { Txt("Tambah Tempat", 15, true, Color.White) }
                TextButton(
                    onClick = { askPlaceContribution = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                ) { Txt("Nanti Saja", 14, true, Color(0xFF4F6255)) }
            }
        }
    }

    val item = pending.firstOrNull() ?: return
    val dismiss = { ReminderEvents.dismiss(context, item.id) }
    if (item.kind == ReminderKind.Work) {
        RestSheet(item, suggestions, origin, extras, onChoose, onPlaces, onPause, dismiss)
        return
    }
    val minutes = (item.durationMillis / 60_000L).coerceAtLeast(10L)
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(44.dp).background(OnboardingMint, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Txt("🛋️", 22)
                }
                Surface(color = OnboardingMint, shape = CircleShape) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NavGlyph(7, OnboardingGreen)
                        Txt("Terdeteksi $minutes Menit", 13, true, OnboardingGreen)
                    }
                }
            }
            Txt("Apakah Anda Sedang Beristirahat?", 22, true)
            Txt(
                "Sahaya mendeteksi Anda tidak keluar atau berpindah lokasi selama $minutes menit terakhir. Catat waktu ini sebagai istirahat agar skor lelahmu berkurang?",
                14,
                color = Color(0xFF4F6255),
            )
            Spacer(Modifier.size(4.dp))
            Button(
                onClick = {
                    val stop = ReminderEvents.takeStopContribution(context, item.id)
                    val lat = stop?.latitude
                    val lon = stop?.longitude
                    if (lat != null && lon != null && !isNearKnownFoodPlace(lat, lon, nearbyPlaces)) {
                        askPlaceContribution = Triple(lat, lon, false)
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF28B463), contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            ) { Txt("Ya, Sedang Istirahat", 15, true, Color.White) }
            TextButton(
                onClick = dismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            ) { Txt("Tidak, Tetap Aktif", 15, true, Color(0xFF1A2E22)) }
        }
    }
}
