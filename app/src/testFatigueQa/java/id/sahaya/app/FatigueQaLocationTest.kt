package id.sahaya.app
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
class FatigueQaLocationTest {
    @Test fun prioritizesFreshAndKeepsSavedOrigin() {
        val at=Instant.parse("2026-11-24T11:00:00Z")
        val saved=QaAnchor(QaPoint(0.0,0.0),at,true)
        val live=QaAnchor(QaPoint(1.0,1.0),at.plusSeconds(1),false)
        assertEquals(live,pickQaAnchor(live,saved))
        assertEquals(saved,pickQaAnchor(live.copy(at=at.minusSeconds(1)),saved))
        assertEquals(live.copy(at=at),pickQaAnchor(live.copy(at=at),saved))
        assertNull(pickQaAnchor(null,null))
    }
}
