package id.sahaya.app

import java.time.Instant

internal enum class PrepLead(val minutes: Long) { Thirty(30), Five(5) }
internal data class PrepMoment(val shift: ShiftWindow, val lead: PrepLead) {
    val at: Instant get() = shift.start.minusSeconds(lead.minutes * 60)
}
internal fun prepMoments(shift: ShiftWindow): List<PrepMoment> =
    PrepLead.entries.map { PrepMoment(shift, it) }.sortedBy { it.at }

internal fun nextPrepShift(schedule: WorkSchedule, now: Instant): ShiftWindow? {
    if (schedule.start == schedule.end) return null
    val today = now.atZone(TRIP_ZONE).toLocalDate()
    return (0L..7L).asSequence()
        .map { today.plusDays(it).atTime(schedule.start).atZone(TRIP_ZONE).toInstant() }
        .filter { it > now }
        .mapNotNull(schedule::windowAt)
        .firstOrNull()
}

internal fun duePrep(shift: ShiftWindow, now: Instant): PrepMoment? {
    if (now >= shift.start) return null
    return prepMoments(shift).lastOrNull { it.at <= now }
}

internal enum class DriverWeather(val title: String, val messages: List<String>) {
    Hot("☀️💧 Ingat minum", listOf(
        "☀️ Diprakirakan panas. Siapkan air minum untuk perjalanan.",
        "💧 Cuaca diprakirakan panas. Isi botol minum sebelum berangkat.",
        "☀️💧 Hari ini diprakirakan panas saat shift. Saat menepi dengan aman, sempatkan minum.",
    )),
    Rain("🌧️☔ Bawa jas hujan", listOf(
        "🌧️ Ada prakiraan hujan. Siapkan jas hujan sebelum berangkat.",
        "☔ Hujan diprakirakan saat shift. Simpan jas hujan di tempat yang mudah dijangkau.",
        "🌧️☔ Diprakirakan hujan. Kalau perlu memakai jas hujan, menepi dulu di tempat aman.",
    )),
}
internal fun weatherReminders(advice: PrepAdvice): List<DriverWeather> = buildList {
    if (advice.hasFreshForecast && advice.hotAt != null) add(DriverWeather.Hot)
    if (advice.hasFreshForecast && advice.rainAt != null) add(DriverWeather.Rain)
}

internal data class PrepAdvice(val rainAt: Instant?, val hotAt: Instant?, val hasFreshForecast: Boolean)
internal fun prepAdvice(shift: ShiftWindow, now: Instant, slots: List<BmkgSlot>): PrepAdvice {
    val eligible = slots.asSequence().filter { slot ->
        val issue = slot.issuedAt ?: return@filter false
        issue >= now.minusSeconds(18L * 3_600) && issue <= now.plusSeconds(600) &&
            slot.at < shift.end && slot.at.plusSeconds(10_800) > shift.start
    }.sortedBy { it.at }.toList()
    val rain = eligible.firstOrNull { slot ->
        val label = slot.label.lowercase(java.util.Locale.ROOT).trim()
        Regex("\\bhujan\\b").containsMatchIn(label) &&
            !Regex("\\b(tidak|tanpa|bukan)\\s+(ada\\s+)?hujan\\b").containsMatchIn(label)
    }
    return PrepAdvice(rain?.at, eligible.firstOrNull { it.celsius >= 32 }?.at, eligible.isNotEmpty())
}
