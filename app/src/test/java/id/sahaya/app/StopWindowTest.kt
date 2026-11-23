package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test

class StopWindowTest {
    @Test fun idleBeforeTravelDoesNotQualifyAndAfterTravelFiresOnlyOnce() {
        val stop = StopWindow()
        for (i in 0L..65) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(660_000, BOGOR_LAT, BOGOR_LON, 10f, true))
        for (i in 67L..95) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(959_999, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertEquals(300_000L, stop.sample(960_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(970_000, BOGOR_LAT, BOGOR_LON, 10f, false))
    }

    @Test fun movementRearmsAfterAReportedStop() {
        val stop = StopWindow()
        stop.sample(0, BOGOR_LAT, BOGOR_LON, 10f, true)
        for (i in 1L..29) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertEquals(300_000L, stop.sample(300_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(310_000, BOGOR_LAT, BOGOR_LON, 10f, true))
        for (i in 32L..60) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertEquals(300_000L, stop.sample(610_000, BOGOR_LAT, BOGOR_LON, 10f, false))
    }

    @Test fun sparseOrInaccurateSamplesCannotConfirmFiveMinuteStop() {
        val stop = StopWindow()
        stop.sample(10_000, BOGOR_LAT, BOGOR_LON, 10f, true)
        assertNull(stop.sample(610_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(620_000, BOGOR_LAT, BOGOR_LON, 60f, false))
        for (i in 63L..92) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 12f, false))
        assertEquals(300_000L, stop.sample(930_000, BOGOR_LAT, BOGOR_LON, 12f, false))
    }
}
