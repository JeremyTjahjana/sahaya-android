package id.sahaya.app
import java.time.*

data class WorkSchedule(val days: Set<DayOfWeek>, val start: LocalTime, val end: LocalTime) {
    fun includes(at: LocalDateTime): Boolean {
        val time = at.toLocalTime()
        if (start == end) return false
        if (start < end) return at.dayOfWeek in days && time >= start && time < end
        return (time >= start && at.dayOfWeek in days) ||
            (time < end && at.minusDays(1).dayOfWeek in days)
    }
}

data class WorkSession(val changeAt: Long, val workingMs: Long = 0, val resting: Boolean = false, val finished: Boolean = false) {
    fun elapsed(now: Long): Long = workingMs + if (resting || finished) 0 else (now - changeAt).coerceAtLeast(0)
    fun transition(now: Long, rest: Boolean = false, finish: Boolean = false): WorkSession =
        if (finished || now < changeAt) this else WorkSession(now, elapsed(now), rest && !finish, finish)
}
