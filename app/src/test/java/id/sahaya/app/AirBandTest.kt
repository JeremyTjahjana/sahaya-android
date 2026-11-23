package id.sahaya.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AirBandTest {
    @Test fun regionalValuesUseThreeBandsWithoutPretendingToBeAnIndex() {
        assertEquals(AirBand.Clean, airBand(0.0))
        assertEquals(AirBand.Clean, airBand(15.5))
        assertEquals(AirBand.Fair, airBand(15.6))
        assertEquals(AirBand.Fair, airBand(55.4))
        assertEquals(AirBand.Dirty, airBand(55.5))
        assertEquals(AirBand.Dirty, airBand(92.0))
    }

    @Test fun missingOrInvalidReadingDoesNotShowCleanAir() {
        assertNull(airBand(Double.NaN))
        assertNull(airBand(-1.0))
        assertNull(airBand(Double.POSITIVE_INFINITY))
    }
}
