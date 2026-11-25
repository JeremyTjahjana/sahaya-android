package id.sahaya.app

import androidx.compose.runtime.*
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

internal enum class QaClock(val label: String, val points: Double) {
    NONE("Tidak", 0.0), EARLY("00.00–02.00 WIB", 8.0), NIGHT("02.00–06.00 WIB", 15.0), AFTERNOON("14.00–16.00 WIB", 5.0)
}
internal enum class QaField { SLEEP, WAKE, RIDE, HOT, REST }
internal data class QaDuration(val hours: String, val minutes: String)
internal data class QaDraft(
    val sleep: LocalTime = LocalTime.of(0, 30), val wake: LocalTime = LocalTime.of(5, 45),
    val ride: QaDuration = QaDuration("4", "20"), val hot: QaDuration = QaDuration("1", "45"),
    val rest: String = "30", val clock: QaClock = QaClock.NONE,
    val sleepText: String? = null, val wakeText: String? = null,
)
internal data class QaCalculation(val result: FatigueResult?, val errors: Map<QaField, String>)
internal fun qaCalculate(day: LocalDate, draft: QaDraft): QaCalculation {
    val errors = mutableMapOf<QaField, String>()
    val sleepTime = if (draft.sleepText == null) draft.sleep else runCatching { LocalTime.parse(draft.sleepText.replace('.', ':')) }.getOrNull()
    val wakeTime = if (draft.wakeText == null) draft.wake else runCatching { LocalTime.parse(draft.wakeText.replace('.', ':')) }.getOrNull()
    if (sleepTime == null) errors[QaField.SLEEP] = "Isi jam mulai tidur JJ:MM yang valid."
    if (wakeTime == null) errors[QaField.WAKE] = "Isi jam bangun JJ:MM yang valid."
    fun minutes(value: QaDuration, field: QaField): Int? {
        val h = value.hours.toIntOrNull()?.takeIf { it in 0..24 }
        val m = value.minutes.toIntOrNull()?.takeIf { it in 0..59 }
        val total = if (h != null && m != null) (h * 60 + m).takeIf { it <= 1440 } else null
        if (total == null) errors[field] = "Isi 0–24 jam dan 0–59 menit, maksimum 24 jam."
        return total
    }
    val ride = minutes(draft.ride, QaField.RIDE)
    val hot = minutes(draft.hot, QaField.HOT)
    val rest = draft.rest.toIntOrNull()?.takeIf { it in 0..1440 }
    if (rest == null || (ride != null && rest + ride > 1440)) errors[QaField.REST] = "Berkendara dan istirahat maksimal 24 jam."
    if (hot != null && ride != null && hot > ride) errors[QaField.HOT] = "Panas tidak boleh melebihi berkendara."
    if (sleepTime != null && sleepTime == wakeTime) errors[QaField.WAKE] = "Jam bangun harus berbeda dari mulai tidur."
    if (errors.isNotEmpty()) return QaCalculation(null, errors)
    val at = day.atTime(18, 0).atZone(FATIGUE_WIB).toInstant()
    val wake = day.atTime(wakeTime!!).atZone(FATIGUE_WIB).toInstant().let { if (it > at) it.minusSeconds(86400) else it }
    val sleep = wake.atZone(FATIGUE_WIB).toLocalDate().atTime(sleepTime!!).atZone(FATIGUE_WIB).toInstant()
        .let { if (it >= wake) it.minusSeconds(86400) else it }
    val sleepMinutes = FatigueSpan(sleep, wake).intersect(FatigueSpan(at.minusSeconds(86400), at))?.minutes ?: 0.0
    return QaCalculation(fatigueResultFromFeatures(at, sleepMinutes, Duration.between(wake, at).toMillis() / 60_000.0,
        draft.clock.points, ride!!.toDouble(), fatigueRestCredit(fatigueAddRideLoad(0.0, ride.toDouble()), rest!!.toDouble()),
        hot!! / 60.0 * fatigueExcessHeat(32.0, 65.0), hot.toDouble()), emptyMap())
}
internal class QaSession(day: LocalDate) {
    var day by mutableStateOf(day); private set
    var draft by mutableStateOf(QaDraft())
    var applied by mutableStateOf(checkNotNull(qaCalculate(day, draft).result)); private set
    fun apply(): Boolean {
        val result = qaCalculate(day, draft).result ?: return false
        applied = result
        return true
    }
    fun resetDraft() { draft = QaDraft() }
    fun open(date: LocalDate) { if (date != day) { day = date; resetDraft(); apply() } }
    fun appliedFor(date: LocalDate): FatigueResult? = applied.takeIf { date == day }
}
internal object FatigueQaState { val session = QaSession(LocalDate.now(FATIGUE_WIB)) }
