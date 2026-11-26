package id.sahaya.app
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
class FatigueLiveTest {
    private val at = Instant.parse("2026-11-24T11:00:00Z")
    private val end = at.toEpochMilli()
    private fun row(start: Long, finish: Long, moving: Boolean = true, generation: String = "a") =
        FatigueCaptureInterval(end + start * 60_000, end + finish * 60_000, moving, generation)
    @Test fun gapsAreNotCleanInactiveTime() {
        val gap = fatigueRecordedActivity(listOf(row(-60,-50),row(-40,-30)), at)
        assertTrue(gap.hasGap); assertNotNull(gap.rides); assertEquals(20.0,gap.recordedMinutes,0.0)
        assertNull(fatigueRecordedActivity(emptyList(),at).rides)
        assertNotNull(fatigueRecordedActivity(listOf(row(-60,-50),row(-40,-30,generation="b")),at).rides)
        assertEquals(emptyList<FatigueSpan>(),fatigueRecordedActivity(listOf(row(-30,0,false)),at).rides)
    }
    @Test fun gapCannotBeConfirmedAsObservedBreak() {
        assertNull(fatigueBreakCandidate(listOf(row(-10,-8,false),row(-6,-3,false)),at))
        assertNull(fatigueBreakCandidate(listOf(row(-10,-7,false),row(-7,-4,true),row(-4,0,false)),at))
        assertNull(fatigueBreakCandidate(listOf(row(-180,-150,false)),at))
        val candidate = fatigueBreakCandidate(listOf(row(-10,-5,false),row(-5,0,false)),at)!!
        assertEquals(600_000,candidate.endWall-candidate.startWall)
    }
    @Test fun coverageClipsToRollingWindow() {
        val activity=fatigueRecordedActivity(listOf(row(-1500,-1400)),at)
        assertEquals(40.0,activity.recordedMinutes,0.0)
    }
}
