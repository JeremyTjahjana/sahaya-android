package id.sahaya.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.*
import android.os.Build
import android.os.SystemClock
import com.google.android.gms.location.*

internal object HomeGeofencing {
    private const val ACTION = "id.sahaya.app.HOME_TRANSITION"
    private fun prefs(context: Context) = context.getSharedPreferences("tracking_home", Context.MODE_PRIVATE)
    private var request = 0L
    fun registered(context: Context): Boolean {
        val p=prefs(context)
        return p.getString("registered_revision",null)==HomeLocationStore.revision(context) &&
            p.getLong("registered_at",Long.MAX_VALUE) <= SystemClock.elapsedRealtime()
    }
    private fun pending(context: Context) = PendingIntent.getBroadcast(context, 77,
        Intent(context, HomeTransitionReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
    private fun eligible(context: Context): Boolean {
        val prefs = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        return prefs.getBoolean("onboarded_v3", false) && prefs.trackingAllowed() &&
            HomeLocationStore.read(context)?.gated == true && context.hasPreciseLocation() &&
            context.hasBackgroundLocation() && context.isLocationEnabled() && context.trackingCanNotify()
    }
    @Synchronized fun invalidate(context: Context) { request++; prefs(context).edit().remove("registered_revision").apply() }
    @SuppressLint("MissingPermission")
    @Synchronized fun sync(context: Context) {
        if (!context.hasGms()) { prefs(context).edit().remove("registered_revision").apply(); return }
        val client = LocationServices.getGeofencingClient(context)
        if (!eligible(context)) {
            request++; prefs(context).edit().remove("registered_revision").apply()
            client.removeGeofences(pending(context))
            return
        }
        val revision = HomeLocationStore.revision(context)
        if (registered(context)) return
        val home = HomeLocationStore.read(context) ?: return
        val token = ++request
        prefs(context).edit().remove("registered_revision").apply()
        val at = SystemClock.elapsedRealtime()
        val fence = Geofence.Builder().setRequestId(revision)
            .setCircularRegion(home.latitude!!, home.longitude!!, HOME_RADIUS_METERS)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT).build()
        try {
            client.addGeofences(GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_EXIT)
                .addGeofence(fence).build(), pending(context)).addOnSuccessListener {
                if (token == request && eligible(context) && HomeLocationStore.revision(context) == revision) {
                    prefs(context).edit().putString("registered_revision",revision).putLong("registered_at",at).putLong("previous_event",0).apply()
                }
            }.addOnFailureListener { if (token == request) prefs(context).edit().remove("registered_revision").apply() }
        } catch (_: SecurityException) { prefs(context).edit().remove("registered_revision").apply() }
    }
    @Synchronized fun accept(context: Context, intent: Intent): Int? {
        if (intent.action != ACTION || !eligible(context) || !registered(context)) return null
        val event = GeofencingEvent.fromIntent(intent) ?: return null
        if (event.hasError() || event.triggeringGeofences?.any { it.requestId == HomeLocationStore.revision(context) } != true) return null
        val transition = event.geofenceTransition
        if (transition != Geofence.GEOFENCE_TRANSITION_EXIT && transition != Geofence.GEOFENCE_TRANSITION_ENTER) return null
        val at = event.triggeringLocation?.elapsedRealtimeNanos?.div(1_000_000) ?: return null
        val p=prefs(context)
        if (!freshHomeEvent(at, p.getLong("registered_at",Long.MAX_VALUE), p.getLong("previous_event",0), SystemClock.elapsedRealtime())) return null
        p.edit().putLong("previous_event",at).apply()
        return transition
    }
}

internal class HomeTransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (HomeGeofencing.accept(context, intent)) {
            Geofence.GEOFENCE_TRANSITION_EXIT -> {
                val decision = trackingStart(trackingFacts(context, StartOrigin.HomeEvent, 0L))
                if (decision == StartDecision.Start) try { TrackingStarter.launch(context, DriveTracking.HOME, SystemClock.elapsedRealtime()) }
                catch (_: RuntimeException) { TrackingStarter.fallback(context) }
            }
            // ENTER is a wake-up hint only; the GPS gate confirms arrival before ending a route.
            Geofence.GEOFENCE_TRANSITION_ENTER -> Unit
        }
    }
}
