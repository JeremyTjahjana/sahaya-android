package id.sahaya.app

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow

internal val FATIGUE_WIB: ZoneId = ZoneId.of("Asia/Jakarta")
internal const val FATIGUE_VERSION = 0
internal data class FatigueSpan(val start: Instant, val end: Instant) {
    init { require(start < end) }
    val minutes: Double get() = Duration.between(start, end).toMillis() / 60_000.0
    fun intersect(other: FatigueSpan): FatigueSpan? {
        val from = maxOf(start, other.start)
        val to = minOf(end, other.end)
        return if (from < to) FatigueSpan(from, to) else null
    }
}
internal data class FatigueBreak(val id: String, val span: FatigueSpan, val confirmedAt: Instant) {
    init { require(confirmedAt >= span.end) }
}
internal data class FatigueWeather(val span: FatigueSpan, val celsius: Double, val rh: Double) {
    init { require(celsius.isFinite() && celsius in -80.0..65.0 && rh.isFinite() && rh in 0.0..100.0) }
}
internal data class FatigueInput(
    val at: Instant,
    val asleep: List<FatigueSpan>? = null,
    val wokeAt: Instant? = null,
    val rides: List<FatigueSpan>? = null,
    val breaks: List<FatigueBreak> = emptyList(),
    val weather: List<FatigueWeather> = emptyList(),
    val priorSleepMinutesByDay: List<Double> = emptyList(),
)
internal data class FatigueParts(
    val sleep: Double?, val awake: Double?, val clock: Double,
    val rideLong: Double?, val rideShort: Double?, val heat: Double?,
    val sleepDebt: Double = 0.0,
) {
    val all get() = listOf(sleep, awake, clock, rideLong, rideShort, heat, sleepDebt)
    val total: Double? get() = if (all.any { it == null }) null else all.sumOf { checkNotNull(it) }
    val score: Int? get() = total?.let { floor(it + 0.5).toInt().coerceIn(0, 100) }
}
internal data class FatigueResult(
    val at: Instant, val parts: FatigueParts, val sleepMinutes: Double?, val awakeMinutes: Double?,
    val rideMinutes: Double?, val hotMinutes: Double?, val recentLoadMinutes: Double?,
    val missing: Set<FatigueMissing>,
    val sleepDebtHours: Double = 0.0,
)
internal enum class FatigueMissing { SLEEP, WAKE, RIDES, WEATHER }
private fun clip(x: Double) = x.coerceIn(0.0, 1.0)
internal fun fatigueClockPoints(localHour: Int): Double = when (localHour) {
    in 0..1 -> 8.0
    in 2..5 -> 15.0
    in 14..15 -> 5.0
    else -> 0.0
}
internal fun unionFatigueSpans(spans: List<FatigueSpan>): List<FatigueSpan> = buildList {
    for (span in spans.sortedBy { it.start }) {
        val previous = lastOrNull()
        if (previous != null && span.start <= previous.end) {
            set(lastIndex, FatigueSpan(previous.start, maxOf(previous.end, span.end)))
        } else add(span)
    }
}
internal fun fatigueHeatIndexC(celsius: Double, rh: Double): Double {
    val t = celsius * 1.8 + 32.0
    val s = (0.5 * (t + 61.0 + (t - 68.0) * 1.2 + rh * 0.094) + t) / 2.0
    if (s < 80.0) return (s - 32.0) / 1.8
    var hi = -42.379 + 2.04901523 * t + 10.14333127 * rh - 0.22475541 * t * rh -
        0.00683783 * t * t - 0.05481717 * rh * rh + 0.00122874 * t * t * rh +
        0.00085282 * t * rh * rh - 0.00000199 * t * t * rh * rh
    if (rh < 13 && t in 80.0..112.0) {
        hi -= (13.0 - rh) / 4.0 * kotlin.math.sqrt((17.0 - kotlin.math.abs(t - 95.0)) / 17.0)
    } else if (rh > 85 && t in 80.0..87.0) {
        hi += (rh - 85.0) / 10.0 * (87.0 - t) / 5.0
    }
    return (hi - 32.0) / 1.8
}
internal fun fatigueRecentLoad(
    rides: List<FatigueSpan>, breaks: List<FatigueBreak>, window: FatigueSpan
): Double {
    val events = rides.map { it to false } + breaks.asSequence()
        .filter { it.confirmedAt <= window.end && it.span.end <= window.end }
        .distinctBy { it.id }.mapNotNull { it.span.intersect(window)?.let { s -> s to true } }.toList()
    return events.sortedBy { it.first.end }.fold(0.0) { load, (span, rest) ->
        if (rest) fatigueRestCredit(load, span.minutes) else fatigueAddRideLoad(load, span.minutes)
    }
}
internal fun fatigueAddRideLoad(load: Double, rideMinutes: Double) = (load + rideMinutes).coerceAtMost(120.0)
internal fun fatigueRestCredit(load: Double, restMinutes: Double) = load * 0.5.pow(restMinutes / 30.0)
internal fun fatigueExcessHeat(celsius: Double, rh: Double) = max(fatigueHeatIndexC(celsius, rh) - 32.0, 0.0)

internal fun fatigueCumulativeSleepDebtHours(priorSleepMinutesByDay: List<Double>): Double =
    priorSleepMinutesByDay.sumOf { minutes -> max(0.0, 7.0 - minutes.coerceAtLeast(0.0) / 60.0) }

internal fun fatigueResultFromFeatures(
    at: Instant,
    sleepMinutes: Double?,
    awakeMinutes: Double?,
    clockPoints: Double,
    rideMinutes: Double?,
    recentLoadMinutes: Double?,
    degreeHours: Double?,
    hotMinutes: Double?,
    sleepDebtHours: Double = 0.0,
): FatigueResult {
    val debtHours = sleepDebtHours.coerceAtLeast(0.0)
    val debtPoints = 15.0 * clip(debtHours / 10.0)
    return FatigueResult(at, FatigueParts(
        sleepMinutes?.let { 30.0 * clip((7.0 - it / 60.0) / 3.0) },
        awakeMinutes?.let { 25.0 * clip((it / 60.0 - 12.0) / 8.0) },
        clockPoints,
        rideMinutes?.let { 12.0 * clip(it / 360.0) },
        recentLoadMinutes?.let { 8.0 * clip(it / 120.0) },
        degreeHours?.let { 10.0 * clip(it / 12.0) },
        debtPoints,
    ), sleepMinutes, awakeMinutes, rideMinutes, hotMinutes, recentLoadMinutes, buildSet {
        if (sleepMinutes == null) add(FatigueMissing.SLEEP)
        if (awakeMinutes == null) add(FatigueMissing.WAKE)
        if (rideMinutes == null) add(FatigueMissing.RIDES)
        if (degreeHours == null && rideMinutes != null) add(FatigueMissing.WEATHER)
    }, debtHours)
}

internal fun fatigueScore(input: FatigueInput): FatigueResult {
    val at = input.at
    val window = FatigueSpan(at.minus(Duration.ofHours(24)), at)
    val sleep = input.asleep?.let { unionFatigueSpans(it.mapNotNull { s -> s.intersect(window) }).sumOf { s -> s.minutes } }
    val awake = input.wokeAt?.takeIf { it <= at && it >= window.start }?.let { Duration.between(it, at).toMillis() / 60_000.0 }
    val rides = input.rides?.let { unionFatigueSpans(it.mapNotNull { s -> s.intersect(window) }) }
    val rideMinutes = rides?.sumOf { it.minutes }
    // Keep ride break boundaries. Valid adapters exclude overlaps with confirmed breaks.
    val recent = rides?.let { fatigueRecentLoad(it, input.breaks, window) }
    val cw = input.weather.sortedBy { it.span.start }
    val overlaps = cw.zipWithNext().any { (a, b) -> a.span.end > b.span.start }
    var covered = 0.0
    var hot = 0.0
    var degreeHours = 0.0
    if (!overlaps) for (ride in rides.orEmpty()) for (slot in cw) {
        val intersection = ride.intersect(slot.span) ?: continue
        val heat = fatigueExcessHeat(slot.celsius, slot.rh)
        covered += intersection.minutes
        degreeHours += intersection.minutes / 60.0 * heat
        if (heat > 0.0) hot += intersection.minutes
    }
    val heatKnown = rideMinutes != null && (rideMinutes == 0.0 ||
        (!overlaps && kotlin.math.abs(covered - rideMinutes) < 0.000001))
    val debtHours = fatigueCumulativeSleepDebtHours(input.priorSleepMinutesByDay)
    return fatigueResultFromFeatures(
        at, sleep, awake, fatigueClockPoints(at.atZone(FATIGUE_WIB).hour), rideMinutes, recent,
        degreeHours.takeIf { heatKnown }, hot.takeIf { heatKnown }, debtHours
    )
}

internal data class SleepRecommendation(
    val durationMinutes: Int,
    val bedTime: java.time.LocalTime,
    val wakeTime: java.time.LocalTime,
    val levelLabel: String,
    val guidance: String,
)

internal fun fatigueSleepRecommendation(
    score: Int?,
    wakeTime: java.time.LocalTime = java.time.LocalTime.of(5, 30),
): SleepRecommendation {
    val (minutes, level, guidance) = when {
        score != null && score >= 65 -> Triple(540, "Kelelahan tinggi", "Prioritaskan tidur lebih panjang untuk pemulihan penuh.")
        score != null && score >= 35 -> Triple(480, "Kelelahan sedang", "Butuh tidur penuh agar stamina kembali optimal besok.")
        else -> Triple(450, "Kelelahan ringan", "Jaga pola tidur teratur agar tetap bugar di jalan.")
    }
    return SleepRecommendation(minutes, wakeTime.minusMinutes(minutes.toLong()), wakeTime, level, guidance)
}
