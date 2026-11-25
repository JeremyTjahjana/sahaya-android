package id.sahaya.app

internal const val HOME_RADIUS_METERS = 100f
internal enum class HomeSide { Unknown, Inside, Outside }
internal data class HomeGateState(
    val side: HomeSide = HomeSide.Unknown,
    val candidate: HomeSide = HomeSide.Unknown,
    val last: TripFix? = null,
    val newestElapsed: Long = -1L,
) {
    fun interrupted() = HomeGateState(newestElapsed = newestElapsed)
}
internal data class HomeGateStep(val next: HomeGateState, val record: Boolean = false, val arrived: Boolean = false)

internal fun homeGateStep(state: HomeGateState, fix: TripFix?, now: Long, fromHome: Double,
    distance: (TripFix, TripFix) -> Double): HomeGateStep {
    if (fix == null || !fix.isCaptureFix(now) || fix.elapsed <= state.newestElapsed)
        return HomeGateStep(state.interrupted())
    val initial = HomeGateState(newestElapsed = fix.elapsed)
    val last = state.last
    val dt = if (last != null) fix.elapsed - last.elapsed else Long.MAX_VALUE
    if (last != null && dt <= 45_000 && !continuousTripPair(dt, distance(last, fix)))
        return HomeGateStep(initial)
    val side = when {
        !fromHome.isFinite() || fromHome < 0 -> HomeSide.Unknown
        fromHome - fix.accuracy > HOME_RADIUS_METERS -> HomeSide.Outside
        fromHome + fix.accuracy <= HOME_RADIUS_METERS -> HomeSide.Inside
        else -> HomeSide.Unknown
    }
    if (side == HomeSide.Unknown) return HomeGateStep(initial)
    val confirmed = dt <= 45_000 && (state.side == side || state.candidate == side)
    if (!confirmed) return HomeGateStep(initial.copy(candidate = side, last = fix))
    return HomeGateStep(initial.copy(side = side, last = fix), side == HomeSide.Outside,
        side == HomeSide.Inside && state.side != HomeSide.Inside)
}

internal const val HOME_EVENT_MAX_AGE_MS = 5 * 60_000L
internal fun freshHomeEvent(at: Long, registeredAt: Long, previousAt: Long, now: Long): Boolean =
    at > 0 && at >= registeredAt && at > previousAt && now - at in 0L..HOME_EVENT_MAX_AGE_MS
