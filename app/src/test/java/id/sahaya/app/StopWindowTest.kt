package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test

class StopWindowTest {
    @Test fun idleBeforeTravelDoesNotQualifyAndAfterTravelFiresOnlyOnce() {
        val stop = StopWindow()
        for (i in 0L..65) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(660_000, BOGOR_LAT, BOGOR_LON, 10f, true))
        for (i in 67L..125) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(1_259_999, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertEquals(STOP_MILLIS, stop.sample(1_260_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(1_270_000, BOGOR_LAT, BOGOR_LON, 10f, false))
    }

    @Test fun movementRearmsAfterAReportedStop() {
        val stop = StopWindow()
        stop.sample(0, BOGOR_LAT, BOGOR_LON, 10f, true)
        for (i in 1L..59) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertEquals(STOP_MILLIS, stop.sample(600_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(610_000, BOGOR_LAT, BOGOR_LON, 10f, true))
        for (i in 62L..120) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertEquals(STOP_MILLIS, stop.sample(1_210_000, BOGOR_LAT, BOGOR_LON, 10f, false))
    }

    @Test fun sparseOrInaccurateSamplesCannotConfirmTenMinuteStop() {
        val stop = StopWindow()
        stop.sample(10_000, BOGOR_LAT, BOGOR_LON, 10f, true)
        assertNull(stop.sample(610_000, BOGOR_LAT, BOGOR_LON, 10f, false))
        assertNull(stop.sample(620_000, BOGOR_LAT, BOGOR_LON, 60f, false))
        for (i in 63L..122) assertNull(stop.sample(i * 10_000, BOGOR_LAT, BOGOR_LON, 12f, false))
        assertEquals(STOP_MILLIS, stop.sample(1_230_000, BOGOR_LAT, BOGOR_LON, 12f, false))
    }
}
