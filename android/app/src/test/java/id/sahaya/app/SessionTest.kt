package id.sahaya.app
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class SessionTest {
    private val monday = WorkSchedule(setOf(DayOfWeek.MONDAY), LocalTime.of(22,0), LocalTime.of(2,0))
    @Test fun overnightBelongsToStartDay() {
        assertTrue(monday.includes(LocalDateTime.of(2026, 11, 24, 1, 0)))
    }
    @Test fun endIsExcluded() {
        assertFalse(monday.includes(LocalDateTime.of(2026, 11, 24, 2, 0)))
        assertFalse(monday.includes(LocalDateTime.of(2026, 11, 23, 1, 0)))
    }
    @Test fun confirmedRestIsNotWorkingTime() {
        val finished = WorkSession(100).transition(300, rest = true).transition(800).transition(1200, finish = true)
        assertEquals(600L, finished.elapsed(9000))
        assertTrue(finished.finished)
    }
    @Test fun staleEventsCannotRewindTime() {
        val working = WorkSession(300)
        assertEquals(working, working.transition(200, rest = true))
    }
}
