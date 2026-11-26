package id.sahaya.app

internal const val HOME_RADIUS_METERS = 100f
internal const val MAX_DEPARTURE_ACCURACY_METERS = 35f
internal const val HOME_DEPARTURE_MAX_GAP_MS = 60_000L
internal const val STATIONARY_LOCK_RADIUS_METERS = 100.0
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
    if (side == HomeSide.Outside && state.side != HomeSide.Outside) {
        // Leaving home always requires 2 consecutive accurate fixes (<= 35 m) strictly outside 100 m
        // so indoor GPS bounces never trigger false departures.
        if (fix.accuracy > MAX_DEPARTURE_ACCURACY_METERS) {
            return HomeGateStep(HomeGateState(newestElapsed = fix.elapsed), record = false)
        }
        val confirmedDeparture = dt in 1L..HOME_DEPARTURE_MAX_GAP_MS && state.candidate == HomeSide.Outside
        return if (confirmedDeparture) {
            HomeGateStep(HomeGateState(side = HomeSide.Outside, last = fix, newestElapsed = fix.elapsed), record = true)
        } else {
            HomeGateStep(HomeGateState(candidate = HomeSide.Outside, last = fix, newestElapsed = fix.elapsed), record = false)
        }
    }
    val stayingOutside = state.side == HomeSide.Outside && side == HomeSide.Outside
    val confirmedInside = side == HomeSide.Inside &&
        dt <= MAX_CONTINUOUS_GAP_MS && (state.side == HomeSide.Inside || state.candidate == HomeSide.Inside)
    if (!stayingOutside && !confirmedInside) {
        val nextSide = if (state.side == HomeSide.Outside && side == HomeSide.Inside) HomeSide.Outside else HomeSide.Unknown
        return HomeGateStep(HomeGateState(side = nextSide, candidate = side, last = fix, newestElapsed = fix.elapsed), record = false)
    }
    return HomeGateStep(
        HomeGateState(side = side, last = fix, newestElapsed = fix.elapsed),
        record = side == HomeSide.Outside,
        arrived = side == HomeSide.Inside && state.side != HomeSide.Inside,
    )
}

internal data class StationaryGateState(
    val anchored: Boolean = true,
    val anchor: TripFix? = null,
    val departureCandidate: TripFix? = null,
    val dwellAnchor: TripFix? = null,
    val dwellSinceElapsed: Long? = null,
    val newestElapsed: Long = -1L,
)

internal data class StationaryGateStep(
    val next: StationaryGateState,
    val allowTracking: Boolean,
    val lockedNow: Boolean = false,
)

/**
 * Prevents jitter tracks while stationary:
 * - Starts anchored in a 100 m bubble until 2 consecutive accurate fixes (<= 35 m) leave 100 m.
 * - While traveling, if the rider remains within 100 m for >= 10 minutes (STOP_MILLIS),
 *   re-locks into the 100 m stationary anchor until genuine departure beyond 100 m.
 */
internal fun stationaryGateStep(
    state: StationaryGateState,
    fix: TripFix?,
    now: Long,
    distance: (TripFix, TripFix) -> Double,
): StationaryGateStep {
    if (fix == null || !fix.isCaptureFix(now) || fix.elapsed <= state.newestElapsed) {
        return StationaryGateStep(state, allowTracking = !state.anchored)
    }
    if (state.anchored) {
        val anchor = state.anchor
            ?: return StationaryGateStep(state.copy(anchor = fix, newestElapsed = fix.elapsed), allowTracking = false)
        val fromAnchor = distance(anchor, fix)
        val clearlyAway = fix.accuracy <= MAX_DEPARTURE_ACCURACY_METERS &&
            fromAnchor.isFinite() && fromAnchor - fix.accuracy > STATIONARY_LOCK_RADIUS_METERS
        if (!clearlyAway) {
            return StationaryGateStep(
                state.copy(departureCandidate = null, newestElapsed = fix.elapsed),
                allowTracking = false,
            )
        }
        val cand = state.departureCandidate
        val confirmed = cand != null &&
            (fix.elapsed - cand.elapsed) in 1L..HOME_DEPARTURE_MAX_GAP_MS &&
            continuousTripPair(fix.elapsed - cand.elapsed, distance(cand, fix))
        if (!confirmed) {
            return StationaryGateStep(
                state.copy(departureCandidate = fix, newestElapsed = fix.elapsed),
                allowTracking = false,
            )
        }
        return StationaryGateStep(
            StationaryGateState(
                anchored = false,
                dwellAnchor = fix,
                dwellSinceElapsed = fix.elapsed,
                newestElapsed = fix.elapsed,
            ),
            allowTracking = true,
        )
    }
    val dwell = state.dwellAnchor
    val since = state.dwellSinceElapsed
    if (dwell == null || since == null) {
        return StationaryGateStep(
            state.copy(dwellAnchor = fix, dwellSinceElapsed = fix.elapsed, newestElapsed = fix.elapsed),
            allowTracking = true,
        )
    }
    val fromDwell = distance(dwell, fix)
    if (!fromDwell.isFinite() || fromDwell > STATIONARY_LOCK_RADIUS_METERS) {
        return StationaryGateStep(
            state.copy(dwellAnchor = fix, dwellSinceElapsed = fix.elapsed, newestElapsed = fix.elapsed),
            allowTracking = true,
        )
    }
    if (fix.elapsed - since >= STOP_MILLIS) {
        return StationaryGateStep(
            StationaryGateState(
                anchored = true,
                anchor = dwell,
                newestElapsed = fix.elapsed,
            ),
            allowTracking = false,
            lockedNow = true,
        )
    }
    return StationaryGateStep(
        state.copy(newestElapsed = fix.elapsed),
        allowTracking = true,
    )
}

internal const val HOME_EVENT_MAX_AGE_MS = 5 * 60_000L
internal fun freshHomeEvent(at: Long, registeredAt: Long, previousAt: Long, now: Long): Boolean =
    at > 0 && at >= registeredAt && at > previousAt && now - at in 0L..HOME_EVENT_MAX_AGE_MS
