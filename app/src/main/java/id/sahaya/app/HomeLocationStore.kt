package id.sahaya.app

import android.content.Context
import java.util.UUID

internal data class HomeLocation(val latitude: Double?, val longitude: Double?, val label: String, val enabled: Boolean) {
    val hasPin get() = latitude?.let { it.isFinite() && it in -90.0..90.0 } == true &&
        longitude?.let { it.isFinite() && it in -180.0..180.0 } == true
    val gated get() = enabled && hasPin
}

internal object HomeLocationStore {
    private fun prefs(context: Context) = context.getSharedPreferences("tracking_home", Context.MODE_PRIVATE)
    fun revision(context: Context): String = prefs(context).getString("revision", "").orEmpty()
    fun read(context: Context): HomeLocation? {
        val p = prefs(context)
        if (!p.contains("label")) return null
        return HomeLocation(p.getString("lat", null)?.toDoubleOrNull(), p.getString("lon", null)?.toDoubleOrNull(),
            p.getString("label", "").orEmpty(), p.getBoolean("enabled", false))
    }
    fun save(context: Context, home: HomeLocation?) {
        val work = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        // Changing the gate invalidates queued writes and requires an explicit resume for existing tracking.
        TrackingStarter.pause(context)
        prefs(context).edit().clear().apply {
            putString("revision", UUID.randomUUID().toString())
            if (home != null) {
                putString("label", home.label.trim().take(200))
                if (home.hasPin) { putString("lat", home.latitude.toString()); putString("lon", home.longitude.toString()) }
                putBoolean("enabled", home.gated)
            }
        }.apply()
        if (!work.getBoolean(TRACKING_ENABLED, false)) work.edit().remove(TRACKING_PAUSED).apply()
        HomeGeofencing.sync(context)
    }
}
