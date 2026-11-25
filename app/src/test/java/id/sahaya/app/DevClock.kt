package id.sahaya.app

import java.time.Instant

internal data class DevClock(val wall: Instant, val workMs: Long = 0, val restOffered: Boolean = false)
internal data class DevWorkAdvance(val clock: DevClock, val offerRest: Boolean)
internal fun DevClock.advanceWall(minutes: Long): DevClock {
    require(minutes in 0..1_440)
    return copy(wall = wall.plusSeconds(minutes * 60))
}
internal fun DevClock.advanceWork(deltaMs: Long): DevWorkAdvance {
    require(deltaMs in 0L..86_400_000L)
    val total = (workMs + deltaMs).coerceAtMost(86_400_000L)
    val offer = !restOffered && workMs < TRIP_REST_MS && total >= TRIP_REST_MS
    return DevWorkAdvance(copy(workMs = total, restOffered = restOffered || offer), offer)
}
