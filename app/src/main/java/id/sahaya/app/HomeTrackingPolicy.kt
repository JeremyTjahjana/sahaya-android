package id.sahaya.app

internal const val HOME_RADIUS_METERS = 100f
internal const val HOME_CLEAR_OUTSIDE_MARGIN_METERS = 50.0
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
    if (fix == null || !fix.isCaptureFix(now) || fix.elapsed <= state.newestElapsed) {
        // Once confirmed outside home, ignore transient bad/stale fixes instead of wiping
        // Outside status and tearing holes into an active ride.
        return if (state.side == HomeSide.Outside) HomeGateStep(state, record = true)
        else HomeGateStep(state.interrupted())
    }
    val last = state.last
    val dt = if (last != null) fix.elapsed - last.elapsed else Long.MAX_VALUE
    if (last != null && dt in 1L..20_000L && !continuousTripPair(dt, distance(last, fix))) {
        return if (state.side == HomeSide.Outside) {
            HomeGateStep(state.copy(newestElapsed = fix.elapsed), record = true)
        } else {
            HomeGateStep(HomeGateState(newestElapsed = fix.elapsed))
        }
    }
    val side = when {
        !fromHome.isFinite() || fromHome < 0 -> HomeSide.Unknown
        fromHome - fix.accuracy > HOME_RADIUS_METERS -> HomeSide.Outside
        fromHome + fix.accuracy <= HOME_RADIUS_METERS -> HomeSide.Inside
        else -> HomeSide.Unknown
    }
    if (side == HomeSide.Unknown) {
        return if (state.side == HomeSide.Outside) {
            HomeGateStep(
                state.copy(last = fix, newestElapsed = fix.elapsed),
                record = fromHome.isFinite() && fromHome > HOME_RADIUS_METERS,
            )
        } else {
            HomeGateStep(HomeGateState(newestElapsed = fix.elapsed))
        }
    }
    val clearlyOutside = side == HomeSide.Outside &&
        fromHome - fix.accuracy > HOME_RADIUS_METERS + HOME_CLEAR_OUTSIDE_MARGIN_METERS
    val stayingOutside = state.side == HomeSide.Outside && side == HomeSide.Outside
    val confirmed = stayingOutside || clearlyOutside ||
        (dt <= MAX_CONTINUOUS_GAP_MS && (state.side == side || state.candidate == side))
    if (!confirmed) {
        val nextSide = if (state.side == HomeSide.Outside && side == HomeSide.Inside) HomeSide.Outside else HomeSide.Unknown
        return HomeGateStep(HomeGateState(side = nextSide, candidate = side, last = fix, newestElapsed = fix.elapsed), record = false)
    }
    return HomeGateStep(
        HomeGateState(side = side, last = fix, newestElapsed = fix.elapsed),
        record = side == HomeSide.Outside,
        arrived = side == HomeSide.Inside && state.side != HomeSide.Inside,
    )
}

internal const val HOME_EVENT_MAX_AGE_MS = 5 * 60_000L
internal fun freshHomeEvent(at: Long, registeredAt: Long, previousAt: Long, now: Long): Boolean =
    at > 0 && at >= registeredAt && at > previousAt && now - at in 0L..HOME_EVENT_MAX_AGE_MS
