package id.sahaya.app
import java.util.Locale
internal const val SIM_STOP_MILLIS = 10 * 60_000L
internal const val WORK_REMINDER_MILLIS = TRIP_REST_MS

internal fun durationClock(millis: Long): String {
    val seconds = millis / 1_000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3_600, seconds / 60 % 60, seconds % 60)
}

internal data class SimulationState(
    val enabled: Boolean = false,
    val wall: java.time.Instant = java.time.Instant.EPOCH,
    val latitude: Double = -6.5971,
    val longitude: Double = 106.8060,
    val moving: Boolean = false,
    val stoppedAtMs: Long? = null,
    val stoppedMs: Long = 0,
    val workMs: Long = 0,
    val workThresholdMs: Long = WORK_REMINDER_MILLIS,
    private val skippedStopMs: Long = 0,
) {
    val workDue get() = enabled && workMs >= workThresholdMs
    val stopDue get() = enabled && stoppedMs >= SIM_STOP_MILLIS

    fun move(east: Float, north: Float): SimulationState {
        if (!enabled || !east.isFinite() || !north.isFinite() || (east == 0f && north == 0f)) return this
        return copy(
            latitude = (latitude + north * 0.00006).coerceIn(-6.62, -6.57),
            longitude = (longitude + east * 0.00006).coerceIn(106.78, 106.83),
            moving = true, stoppedAtMs = null, stoppedMs = 0, skippedStopMs = 0,
        )
    }

    fun release(nowMs: Long): SimulationState =
        if (enabled && moving) copy(moving = false, stoppedAtMs = nowMs) else this

    fun tick(nowMs: Long): SimulationState = if (enabled && stoppedAtMs != null) {
        copy(stoppedMs = ((nowMs - stoppedAtMs).coerceAtLeast(0) + skippedStopMs).coerceAtMost(SIM_STOP_MILLIS))
    } else this

    fun advanceStop(millis: Long, nowMs: Long): SimulationState =
        if (enabled && stoppedAtMs != null && millis > 0) {
            copy(skippedStopMs = (skippedStopMs + millis.coerceAtMost(SIM_STOP_MILLIS)).coerceAtMost(SIM_STOP_MILLIS)).tick(nowMs)
        } else this

    fun prepareStopDemo(nowMs: Long): SimulationState =
        if (enabled && stoppedAtMs != null && !tick(nowMs).stopDue) {
            copy(stoppedAtMs = nowMs, skippedStopMs = SIM_STOP_MILLIS - 5_000).tick(nowMs)
        } else tick(nowMs)

    fun advanceWork(millis: Long): SimulationState =
        if (enabled && millis > 0) copy(workMs = workMs + millis) else this
}
