package id.sahaya.app
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
class FatigueDailyTest {
    @Test fun wakePlanIsSeparate() {
        val wake=Instant.parse("2026-11-23T22:30:00Z")
        val plan=fatigueSleepPlan(Instant.parse("2026-11-23T16:00:00Z"),wake,480)!!
        assertTrue(plan.shortened)
        assertEquals(390,java.time.Duration.between(plan.from,plan.until).toMinutes())
        assertEquals(Instant.parse("2026-11-23T14:30:00Z"),fatigueSleepPlan(Instant.parse("2026-11-23T12:00:00Z"),wake,480)!!.from)
    }
}
