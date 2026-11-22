package id.sahaya.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow

internal fun ProfileDraft.workSchedule(): WorkSchedule = WorkSchedule(
    java.time.DayOfWeek.entries.filter { days and (1 shl (it.value - 1)) != 0 }.toSet(),
    java.time.LocalTime.parse(start), java.time.LocalTime.parse(end)
)

internal fun movementMillis(interval: Long, meters: Float, accuracy: Float): Long =
    if (interval in 1..45_000 && accuracy <= 40f && meters >= maxOf(accuracy, interval * 0.0028f)) interval else 0L

internal enum class TrackingStatus(val label: String) {
    Off("Pencatatan nonaktif"),
    Waiting("Menunggu GPS"),
    Ready("GPS aktif · Akan mencatat saat bergerak pada jadwal kerja"),
    Error("GPS tidak tersedia. Aktifkan lokasi presisi lalu coba lagi.")
}

internal class DriveTracking : Service(), LocationListener {
    companion object {
        val status = MutableStateFlow(TrackingStatus.Off)
        const val STOP = "id.sahaya.app.STOP_DRIVE_TRACKING"
        private const val CHANNEL = "drive_tracking"
        private const val NOTIFICATION_ID = 71
    }

    private lateinit var manager: LocationManager
    private lateinit var prefs: SharedPreferences
    private var previous: Location? = null
    private var listening = false
    private val stopWindow = StopWindow()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        manager = getSystemService(LocationManager::class.java)
        prefs = getSharedPreferences("work", MODE_PRIVATE)
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (listening) return START_NOT_STICKY
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
            !manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            status.value = TrackingStatus.Error
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION_ID, trackingNotification())
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 10_000L, 0f, this, Looper.getMainLooper())
            listening = true
            status.value = TrackingStatus.Waiting
        } catch (_: SecurityException) {
            status.value = TrackingStatus.Error
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onLocationChanged(location: Location) {
        if (!location.hasAccuracy() || location.accuracy > 40f) {
            previous = null
            stopWindow.sample(location.elapsedRealtimeNanos / 1_000_000, location.latitude, location.longitude, Float.NaN, false)
            status.value = TrackingStatus.Waiting
            return
        }
        val last = previous
        previous = location
        status.value = TrackingStatus.Ready
        if (last == null) return
        val interval = (location.elapsedRealtimeNanos - last.elapsedRealtimeNanos) / 1_000_000
        val duration = movementMillis(interval, last.distanceTo(location), maxOf(last.accuracy, location.accuracy))
        val zone = ZoneId.systemDefault()
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(location.time - duration / 2), zone)
        val schedule = runCatching { prefs.profile().workSchedule() }.getOrNull() ?: return
        val withinShift = schedule.includes(at)
        val elapsed = location.elapsedRealtimeNanos / 1_000_000
        if (!withinShift) {
            stopWindow.reset()
            ReminderEvents.clearRealStop(this)
            return
        }
        if (duration > 0L) ReminderEvents.clearRealStop(this)
        stopWindow.sample(elapsed, location.latitude, location.longitude, location.accuracy, duration > 0L)?.let {
            ReminderEvents.onRealStop(this, location.latitude, location.longitude, it)
        }
        if (duration == 0L) return
        val key = "movement_${at.toLocalDate()}"
        val prior = prefs.getLong(key, 0L)
        val total = prior + duration
        prefs.edit().putLong(key, total).apply()
        if (prior < WORK_REMINDER_MILLIS && total >= WORK_REMINDER_MILLIS) ReminderEvents.onRealWork(this, total)
    }

    override fun onProviderDisabled(provider: String) {
        status.value = TrackingStatus.Error
        stopSelf()
    }

    override fun onDestroy() {
        if (listening) manager.removeUpdates(this)
        ReminderEvents.clearRealStop(this)
        if (status.value != TrackingStatus.Error) status.value = TrackingStatus.Off
        super.onDestroy()
    }

    private fun trackingNotification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Pencatatan perjalanan", NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getService(this, 71, Intent(this, DriveTracking::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.sahaya_mark)
            .setContentTitle("Sahaya sedang memantau perjalanan")
            .setContentText("Durasi bergerak dicatat selama jadwal kerja.")
            .setContentIntent(sahayaPendingIntent(this, 71))
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Hentikan", stop).build())
            .build()
    }
}
