package id.sahaya.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.*
import java.time.Instant

internal fun Context.hasPreciseLocation() = ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
internal fun Context.isLocationEnabled(): Boolean = getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER)
internal fun Context.hasActivityPermission()=Build.VERSION.SDK_INT<29 || ContextCompat.checkSelfPermission(this,Manifest.permission.ACTIVITY_RECOGNITION)==PackageManager.PERMISSION_GRANTED
internal fun Context.hasBackgroundLocation()=Build.VERSION.SDK_INT<29 || ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED
internal fun Context.hasGms()=GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)==ConnectionResult.SUCCESS
internal fun SharedPreferences.trackingAllowed() = recordingSelected(getBoolean(TRACKING_ENABLED,false), getBoolean(TRACKING_PAUSED,false))
internal fun SharedPreferences.shiftAt(at: Instant) = runCatching { profile().workSchedule().windowAt(at) }.getOrNull()

internal fun trackingFacts(context: Context, origin: StartOrigin, age: Long? = null): StartFacts {
    val prefs=context.getSharedPreferences("work",Context.MODE_PRIVATE)
    return StartFacts(origin, prefs.getBoolean(TRACKING_ENABLED,false) && prefs.getBoolean("onboarded_v3", false),
        prefs.getBoolean(TRACKING_PAUSED,false), (HomeLocationStore.read(context)?.gated == true || prefs.shiftAt(Instant.now())!=null),
        DriveTracking.status.value in listOf(TrackingStatus.Ready,TrackingStatus.Waiting),
        MainActivity.visible,context.hasGms(),context.hasPreciseLocation(),context.isLocationEnabled(),context.trackingCanNotify(),
        context.hasActivityPermission(),context.hasBackgroundLocation(),age)
}

internal object TrackingStarter {
    const val OPEN="id.sahaya.app.OPEN_TRACKING"
    private const val TRANSITION="id.sahaya.app.VEHICLE_TRANSITION"
    private const val FALLBACK="tracking_fallback"
    private const val TOKEN="tracking_tap_token"
    private const val SHIFT="tracking_tap_shift"
    private val main=Handler(Looper.getMainLooper())
    private fun pending(context: Context)=PendingIntent.getBroadcast(context,74,
        Intent(context,VehicleTransitionReceiver::class.java).setAction(TRANSITION),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT>=31) PendingIntent.FLAG_MUTABLE else 0)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("work",Context.MODE_PRIVATE).edit()
            .putBoolean(TRACKING_ENABLED,enabled).remove(TRACKING_PAUSED).apply()
        if (!enabled) stopCapture(context)
        ScheduleReminder.sync(context)
    }

    fun pause(context: Context) {
        context.getSharedPreferences("work",Context.MODE_PRIVATE).edit().putBoolean(TRACKING_PAUSED,true).apply()
        stopCapture(context)
        ScheduleReminder.sync(context)
    }

    fun resume(context: Context) {
        context.getSharedPreferences("work",Context.MODE_PRIVATE).edit().remove(TRACKING_PAUSED).apply()
        ScheduleReminder.sync(context)
        startVisible(context)
    }

    internal fun stopCapture(context: Context) {
        TripStore.epoch.incrementAndGet()
        clearFallback(context)
        context.stopService(Intent(context,DriveTracking::class.java))
        TripNotices.clear(context)
    }

    @SuppressLint("MissingPermission")
    fun sync(context: Context) {
        val prefs=context.getSharedPreferences("work",Context.MODE_PRIVATE)
        HomeGeofencing.sync(context)
        if (DriveTracking.status.value in listOf(TrackingStatus.Ready,TrackingStatus.Waiting) &&
            (!prefs.trackingAllowed() || !context.hasPreciseLocation() || !context.isLocationEnabled() || !context.trackingCanNotify())) stopCapture(context)
        if (!prefs.trackingAllowed()) clearFallback(context)
        if (!context.hasGms()) return
        val client=ActivityRecognition.getClient(context)
        val enabled=prefs.trackingAllowed() && prefs.getBoolean("onboarded_v3", false) && context.hasActivityPermission()
        try {
            if (!enabled) { client.removeActivityTransitionUpdates(pending(context)); return }
            val transition=ActivityTransition.Builder().setActivityType(DetectedActivity.IN_VEHICLE)
                .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER).build()
            client.requestActivityTransitionUpdates(ActivityTransitionRequest(listOf(transition)),pending(context))
                .addOnFailureListener { fallback(context) }
        } catch (_: SecurityException) { fallback(context) }
    }

    fun startVisible(context: Context) {
        if (trackingStart(trackingFacts(context,StartOrigin.Visible))!=StartDecision.Start) return
        try { launch(context, DriveTracking.FOREGROUND) }
        catch (_: RuntimeException) { DriveTracking.status.value=TrackingStatus.Error }
    }

    fun launch(context: Context, action: String, eventElapsed: Long = -1L) {
        ContextCompat.startForegroundService(context,Intent(context,DriveTracking::class.java).setAction(action)
            .putExtra("event_elapsed",eventElapsed).putExtra("epoch",TripStore.epoch.get()))
    }

    fun clearFallback(context: Context) {
        context.getSharedPreferences("work",Context.MODE_PRIVATE).edit().remove(TOKEN).remove(SHIFT).apply()
        context.getSystemService(NotificationManager::class.java).cancel(74)
    }

    fun fallback(context: Context) {
        // Serialize posting with taps, disable, pause and service startup.
        if (Looper.myLooper()!=Looper.getMainLooper()) {
            main.post { fallback(context.applicationContext) }
            return
        }
        val facts=trackingFacts(context,StartOrigin.Visible)
        if (!facts.inShift || trackingStart(facts.copy(activityVisible=true))!=StartDecision.Start) return
        val manager=context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(FALLBACK,"Mulai rute",NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(FALLBACK)?.importance==NotificationManager.IMPORTANCE_NONE) return
        val token=java.util.UUID.randomUUID().toString()
        val prefs=context.getSharedPreferences("work",Context.MODE_PRIVATE)
        val shift=prefs.shiftAt(Instant.now())
        prefs.edit().putString(TOKEN,token).putLong(SHIFT,shift?.start?.toEpochMilli() ?: 0L).apply()
        val open=PendingIntent.getActivity(context,74,Intent(context,MainActivity::class.java).setAction(OPEN)
            .putExtra(TOKEN,token).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try { manager.notify(74,Notification.Builder(context,FALLBACK).setSmallIcon(R.drawable.sahaya_notification)
            .setContentTitle("Shift dimulai · Mulai pelacakan")
            .setContentText("Ketuk untuk mulai mencatat rute di SAHAYA.")
            .setContentIntent(open).setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).setAutoCancel(true).build()) }
        catch (_: SecurityException) { clearFallback(context) }
    }

    fun handleTap(context: Context,intent: Intent?): Boolean {
        if (intent?.action!=OPEN || !MainActivity.visible) return false
        val prefs=context.getSharedPreferences("work",Context.MODE_PRIVATE)
        val token=intent.getStringExtra(TOKEN) ?: return false
        val shift=prefs.shiftAt(Instant.now())
        if (!prefs.trackingAllowed() || prefs.getString(TOKEN,null)!=token || prefs.getLong(SHIFT,0)!=(shift?.start?.toEpochMilli() ?: 0L)) return false
        clearFallback(context)
        startVisible(context)
        return true
    }
    fun isTransition(intent: Intent)=intent.action==TRANSITION
}

internal class VehicleTransitionReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        if (!TrackingStarter.isTransition(intent) || !ActivityTransitionResult.hasResult(intent)) return
        val result=ActivityTransitionResult.extractResult(intent) ?: return
        val event=result.transitionEvents.lastOrNull {
            it.activityType==DetectedActivity.IN_VEHICLE && it.transitionType==ActivityTransition.ACTIVITY_TRANSITION_ENTER
        } ?: return
        val at=event.elapsedRealTimeNanos/1_000_000
        when (trackingStart(trackingFacts(context,StartOrigin.VehicleEvent,SystemClock.elapsedRealtime()-at))) {
            StartDecision.Start -> try {
                TrackingStarter.launch(context,DriveTracking.AUTO,at)
            } catch (_: RuntimeException) { TrackingStarter.fallback(context) }
            StartDecision.AskForTap -> TrackingStarter.fallback(context)
            StartDecision.Blocked -> Unit
        }
    }
}
