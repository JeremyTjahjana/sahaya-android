package id.sahaya.app

import android.content.SharedPreferences
import java.time.LocalDate

// Public first-day example is independent of the private QA form and never enters trip storage.
internal fun firstDayExample(prefs: SharedPreferences, day: LocalDate, real: FatigueResult): FatigueResult? {
    if (prefs.getBoolean("fatigue_example_retired", false)) return null
    val fixtureDay = prefs.getString("fatigue_example_day", null) ?: return null
    if (fixtureDay != day.toString() || real.parts.score != null) {
        prefs.edit().putBoolean("fatigue_example_retired", true).apply()
        return null
    }
    return fatigueResultFromFeatures(day.atTime(18, 0).atZone(FATIGUE_WIB).toInstant(),
        315.0, 735.0, 0.0, 260.0, fatigueRestCredit(120.0, 30.0), 105.0 / 60 * fatigueExcessHeat(32.0, 65.0), 105.0)
}
