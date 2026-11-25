package id.sahaya.app

import java.time.Instant

internal const val TRACKING_ENABLED = "tracking_enabled"
internal const val TRACKING_PAUSED = "tracking_paused"

internal fun recordingSelected(enabled: Boolean, paused: Boolean) = enabled && !paused

internal enum class StartOrigin { VehicleEvent, HomeEvent, Visible }
internal enum class StartDecision { Blocked, AskForTap, Start }
internal data class StartFacts(
    val origin: StartOrigin,
    val enabled: Boolean,
    val paused: Boolean,
    val inShift: Boolean,
    val active: Boolean,
    val activityVisible: Boolean,
    val playServices: Boolean,
    val precise: Boolean,
    val locationEnabled: Boolean,
    val notificationsEnabled: Boolean,
    val activityRecognition: Boolean,
    val backgroundLocation: Boolean,
    val eventAgeMs: Long? = null,
)
internal fun trackingStart(f: StartFacts): StartDecision {
    if (!f.enabled || f.paused || f.active || !f.playServices || !f.precise || !f.locationEnabled ||
        !f.notificationsEnabled) return StartDecision.Blocked
    return when (f.origin) {
        StartOrigin.VehicleEvent -> {
            if (!f.inShift || !f.activityRecognition || f.eventAgeMs?.let { it in 0L..60_000L } != true)
                StartDecision.Blocked
            else if (!f.backgroundLocation) StartDecision.AskForTap
            else StartDecision.Start
        }
        StartOrigin.HomeEvent -> {
            if (f.eventAgeMs?.let { it in 0L..HOME_EVENT_MAX_AGE_MS } != true) StartDecision.Blocked
            else if (!f.backgroundLocation) StartDecision.AskForTap else StartDecision.Start
        }
        StartOrigin.Visible -> if (f.activityVisible) StartDecision.Start else StartDecision.Blocked
    }
}

internal data class TrackingBucket(val id: Long, val day: String) {
    val scheduled: Boolean get() = id >= 0
}

// Keep an uninterrupted off-shift interval across midnight; Room partitions work by WIB fix date.
internal fun trackingBucket(at: Instant, shift: ShiftWindow?, previous: TrackingBucket? = null): TrackingBucket {
    if (shift != null) return TrackingBucket(shift.start.toEpochMilli(), shift.start.atZone(TRIP_ZONE).toLocalDate().toString())
    if (previous != null && !previous.scheduled) return previous
    val day = at.atZone(TRIP_ZONE).toLocalDate()
    return TrackingBucket(Long.MIN_VALUE + day.toEpochDay(), day.toString())
}

internal fun wallClockStable(startWall: Long,startElapsed: Long,nowWall: Long,nowElapsed: Long): Boolean =
    nowElapsed>=startElapsed && kotlin.math.abs((nowWall-startWall)-(nowElapsed-startElapsed))<=120_000L
