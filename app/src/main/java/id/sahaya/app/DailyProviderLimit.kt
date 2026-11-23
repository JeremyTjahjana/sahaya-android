package id.sahaya.app

import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalDate

internal class DailyProviderLimit(private val prefs: SharedPreferences) {
    companion object { private val lock=Any() }
    fun claim(kind: PlaceCall, now: Instant): Boolean = synchronized(lock) {
        val date = now.atZone(TRIP_ZONE).toLocalDate()
        val kindKey = "quota_${kind.name.lowercase(java.util.Locale.ROOT)}"
        val rawDay = prefs.getString("${kindKey}_day", null)
        val oldDay = try { rawDay?.let(LocalDate::parse) } catch (_: java.time.DateTimeException) { return false }
        val next = nextProviderCount(oldDay, prefs.getInt("${kindKey}_count", 0), date, kind) ?: return false
        return prefs.edit().putString("${kindKey}_day", date.toString()).putInt("${kindKey}_count", next).commit()
    }
}
