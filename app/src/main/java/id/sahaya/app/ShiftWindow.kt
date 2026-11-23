package id.sahaya.app
import java.time.Instant
import java.time.ZoneId
internal val TRIP_ZONE: ZoneId = ZoneId.of("Asia/Jakarta")
internal data class ShiftWindow(val start: Instant, val end: Instant)
internal fun WorkSchedule.windowAt(at: Instant): ShiftWindow? {
    if (start == end) return null
    val local = at.atZone(TRIP_ZONE)
    val overnight = end < start
    val date = if (overnight && local.toLocalTime() < end) local.toLocalDate().minusDays(1) else local.toLocalDate()
    if (date.dayOfWeek !in days) return null
    val from = date.atTime(start).atZone(TRIP_ZONE).toInstant()
    val to = (if (overnight) date.plusDays(1) else date).atTime(end).atZone(TRIP_ZONE).toInstant()
    return ShiftWindow(from, to).takeIf { at >= from && at < to }
}
