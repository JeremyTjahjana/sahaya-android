package id.sahaya.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.time.*
import java.util.concurrent.Executors

internal const val REMINDER_ENABLED="schedule_reminder_enabled"
internal fun Context.canNotify(): Boolean =
    (Build.VERSION.SDK_INT<33 || ContextCompat.checkSelfPermission(this,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED) &&
        getSystemService(NotificationManager::class.java).areNotificationsEnabled()
internal fun sahayaPendingIntent(context: Context,request: Int): PendingIntent=PendingIntent.getActivity(context,request,
    Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
internal fun postDriverWeather(context: Context, kind: DriverWeather, simulated: Boolean, open: PendingIntent): Boolean {
    if (!context.canNotify()) return false
    val manager = context.getSystemService(NotificationManager::class.java)
    val channel = if (simulated) "dev_scenarios" else "driver_weather"
    manager.createNotificationChannel(NotificationChannel(channel, if (simulated) "Mode Dev" else "Prakiraan untuk driver", NotificationManager.IMPORTANCE_DEFAULT))
    if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
    val message = kind.messages.random()
    return try {
        manager.notify((if (simulated) 94 else 96) + kind.ordinal,
            Notification.Builder(context, channel).setSmallIcon(R.drawable.sahaya_notification)
                .setContentTitle((if (simulated) "Simulasi · " else "") + kind.title).setContentText(message)
                .setStyle(Notification.BigTextStyle().bigText(message)).setContentIntent(open)
                .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build())
        true
    } catch (_: SecurityException) { false }
}
internal fun nextWorkStart(schedule: WorkSchedule,now: ZonedDateTime): ZonedDateTime? =
    nextPrepShift(schedule,now.toInstant())?.start?.atZone(now.zone)
internal fun scheduleRevision(prefs: SharedPreferences): String = runCatching {
    val p=prefs.profile(); "${p.days}|${p.start}|${p.end}|${prefs.getBoolean(REMINDER_ENABLED,false)}"
}.getOrDefault("invalid")

internal class ScheduleReminder: BroadcastReceiver() {
    companion object {
        private const val PREP="id.sahaya.app.PREP"
        private const val START="id.sahaya.app.SHIFT_START"
        internal const val OPEN_PREP="id.sahaya.app.OPEN_PREP"
        private const val CHANNEL="shift_preparation"
        private val executor=Executors.newSingleThreadExecutor()
        private fun token(context: Context,request: Int,action: String,start: Long,revision: String)=PendingIntent.getBroadcast(context,request,
            Intent(context,ScheduleReminder::class.java).setAction(action).putExtra("start",start).putExtra("revision",revision),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun sync(context: Context) { executor.execute { reconcile(context) } }
        private fun reconcile(context: Context,after: Instant?=null) {
            val prefs=context.getSharedPreferences("work",Context.MODE_PRIVATE)
            val alarm=context.getSystemService(AlarmManager::class.java)
            val now=Instant.now()
            val revision=scheduleRevision(prefs)
            val schedule=runCatching { prefs.profile().workSchedule() }.getOrNull()
            val next=schedule?.let { nextPrepShift(it,maxOf(now,after ?: now)) }
            for (lead in PrepLead.entries) alarm.cancel(token(context,72+lead.ordinal,PREP,0,""))
            alarm.cancel(token(context,76,START,0,""))
            val enabled=prefs.getBoolean(REMINDER_ENABLED,false) && context.canNotify()
            if (enabled && next!=null) prepMoments(next).filter { it.at>now }.forEach { moment ->
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,moment.at.toEpochMilli(),
                    token(context,72+moment.lead.ordinal,PREP,next.start.toEpochMilli(),revision))
            }
            PrepForecastWorker.schedule(context,next.takeIf { enabled },revision)
            val trackingNext=schedule?.let { nextPrepShift(it,now) }
            if (prefs.trackingAllowed() && trackingNext!=null && context.canNotify()) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trackingNext.start.toEpochMilli(),token(context,76,START,trackingNext.start.toEpochMilli(),revision))
            }
            TrackingStarter.sync(context)
        }
    }
    override fun onReceive(context: Context,intent: Intent) {
        if (intent.action==Intent.ACTION_BOOT_COMPLETED) HomeGeofencing.invalidate(context)
        val pending=goAsync()
        executor.execute {
            try {
                val prefs=context.getSharedPreferences("work",Context.MODE_PRIVATE)
                val now=Instant.now()
                val raw=intent.getLongExtra("start",0)
                val start=Instant.ofEpochMilli(raw)
                val revision=scheduleRevision(prefs)
                val schedule=runCatching { prefs.profile().workSchedule() }.getOrNull()
                val shift=schedule?.windowAt(start)?.takeIf { it.start==start }
                val valid=intent.getStringExtra("revision")==revision && shift!=null
                if (intent.action==PREP && valid && prefs.getBoolean(REMINDER_ENABLED,false) && context.canNotify()) {
                    duePrep(shift!!,now)?.let { moment -> post(context,moment,now) }
                }
                if (intent.action==START && valid && now>=start && schedule?.windowAt(now)?.start==start) TrackingStarter.fallback(context)
                // Late T-5 must re-arm tomorrow even if the old shift has already started.
                val after=if (valid && (now>=start || duePrep(shift!!,now)?.lead==PrepLead.Five)) start else null
                reconcile(context,after)
            } finally { pending.finish() }
        }
    }
    private fun post(context: Context,moment: PrepMoment,now: Instant) {
        val manager=context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Persiapan sebelum kerja",NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE) return
        val prefs=context.getSharedPreferences("prep_delivery",Context.MODE_PRIVATE)
        val key="prep_${moment.shift.start.toEpochMilli()}_${moment.lead.name}"
        if (prefs.getString(key,null)=="SENT") return
        val edit=prefs.edit()
        prefs.all.keys.filter { it.startsWith("prep_") && it.split('_').getOrNull(1)?.toLongOrNull()?.let { start -> start<now.minusSeconds(7*86400).toEpochMilli() }==true }.forEach { edit.remove(it) }
        if (!edit.putString(key,"RESERVED").commit()) return
        val advice=prepAdvice(moment.shift,now,WeatherRepository.snapshot(context)?.second.orEmpty())
        val text=prepText(advice)
        val open=PendingIntent.getActivity(context,72+moment.lead.ordinal,
            Intent(context,MainActivity::class.java).setAction(OPEN_PREP).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (!context.canNotify()) return
        try {
            manager.notify(72+moment.lead.ordinal,Notification.Builder(context,CHANNEL).setSmallIcon(R.drawable.sahaya_notification)
                .setContentTitle("Persiapan kerja · ${moment.lead.minutes} menit lagi").setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build())
            prefs.edit().putString(key,"SENT").commit()
            weatherReminders(advice).forEach { kind ->
                val weatherKey="${key.substringBeforeLast('_')}_${kind.name}"
                if (!prefs.getBoolean(weatherKey,false) && postDriverWeather(context,kind,false,open)) {
                    prefs.edit().putBoolean(weatherKey,true).commit()
                }
            }
        } catch (_: SecurityException) { }
    }
}
