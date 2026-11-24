package id.sahaya.app
import java.time.Duration
import java.time.Instant
internal data class FatigueSleepPlan(val from: Instant, val until: Instant, val shortened: Boolean)
internal fun fatigueSleepPlan(now: Instant, wake: Instant, windowMinutes: Long): FatigueSleepPlan? {
    if (wake <= now || windowMinutes !in 1..1440) return null
    val planned = wake.minus(Duration.ofMinutes(windowMinutes))
    return FatigueSleepPlan(maxOf(now, planned), wake, planned < now)
}
