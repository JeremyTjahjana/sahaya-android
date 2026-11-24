package id.sahaya.app

import android.location.Location
import android.os.SystemClock
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
class FatigueGpsDeviceTest {
    @Test fun rejectsStaleInaccurateAndFuture() {
        val now=Instant.now()
        val elapsed=SystemClock.elapsedRealtimeNanos()
        val fix=Location("test").apply {
            latitude=0.0; longitude=0.0; accuracy=5f
            time=now.toEpochMilli(); elapsedRealtimeNanos=elapsed
        }
        assertNotNull(qaGpsFix(fix,elapsed,now))
        fix.accuracy=41f; assertNull(qaGpsFix(fix,elapsed,now))
        fix.accuracy=5f; assertNull(qaGpsFix(fix,elapsed+61_000_000_000,now))
        fix.elapsedRealtimeNanos=elapsed+1; assertNull(qaGpsFix(fix,elapsed,now))
    }
    @Test fun selectingPinDoesNotMoveGpsAnchor() {
        val anchor=QaAnchor(QaPoint(0.0,0.0),Instant.now(),false)
        var selected=anchor.point
        selected=QaPoint(1.0,1.0)
        assertEquals(QaPoint(0.0,0.0),anchor.point)
        assertNotEquals(anchor.point,selected)
        assertEquals(anchor,pickQaAnchor(anchor,null))
    }
}
