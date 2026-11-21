package id.sahaya.app

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.time.ZonedDateTime

internal const val REMINDER_ENABLED = "schedule_reminder_enabled"

internal fun Context.canNotify(): Boolean =
    (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED) && getSystemService(NotificationManager::class.java).areNotificationsEnabled()

internal fun sahayaPendingIntent(context: Context, request: Int): PendingIntent = PendingIntent.getActivity(
    context, request, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)

internal fun nextWorkStart(schedule: WorkSchedule, now: ZonedDateTime): ZonedDateTime? =
    (0L..7L).asSequence().map { now.toLocalDate().plusDays(it) }
        .filter { it.dayOfWeek in schedule.days }.map { it.atTime(schedule.start).atZone(now.zone) }
        .firstOrNull { it > now }

internal class ScheduleReminder : BroadcastReceiver() {
    companion object {
        private const val ACTION = "id.sahaya.app.SCHEDULE_REMINDER"
        private const val CHANNEL = "schedule_reminder"

        fun sync(context: Context) {
            val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
            val alarm = context.getSystemService(AlarmManager::class.java)
            val pending = PendingIntent.getBroadcast(context, 72,
                Intent(context, ScheduleReminder::class.java).setAction(ACTION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            alarm.cancel(pending)
            if (!prefs.getBoolean(REMINDER_ENABLED, false) || !context.canNotify()) return
            val schedule = runCatching { prefs.profile().workSchedule() }.getOrNull() ?: return
            val next = nextWorkStart(schedule, ZonedDateTime.now()) ?: return
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pending)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        val now = ZonedDateTime.now()
        if (intent.action == ACTION && prefs.getBoolean(REMINDER_ENABLED, false) && context.canNotify() &&
            runCatching { prefs.profile().workSchedule().includes(now.toLocalDateTime()) }.getOrDefault(false)) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Pengingat jadwal", NotificationManager.IMPORTANCE_DEFAULT))
            manager.notify(72, Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.sahaya_mark)
                .setContentTitle("Jadwal kerja Sahaya")
                .setContentText("Jadwal kerja sudah dimulai. Buka Sahaya untuk menyiapkan perjalanan.")
                .setContentIntent(sahayaPendingIntent(context, 72))
                .setAutoCancel(true)
                .build())
        }
        sync(context)
    }
}
