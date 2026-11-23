package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test

class Iteration045Test {
    @Test fun legacyPauseIsShownAsOff() {
        assertFalse(recordingSelected(true, true))
        assertTrue(recordingSelected(true, false))
        assertFalse(recordingSelected(false, false))
    }

    @Test fun temperatureAndRainCanEachHaveTheirOwnReminder() {
        val at = java.time.Instant.EPOCH
        assertEquals(listOf(DriverWeather.Hot, DriverWeather.Rain), weatherReminders(PrepAdvice(at, at, true)))
        assertEquals(emptyList<DriverWeather>(), weatherReminders(PrepAdvice(at, at, false)))
    }

    @Test fun onlyRecentFiniteParticulateReadsAreAccepted() {
        assertTrue(validOpenAir(24.0, 2))
        assertFalse(validOpenAir(Double.NaN, 2))
        assertFalse(validOpenAir(-1.0, 2))
        assertFalse(validOpenAir(24.0, 10_801))
    }
}
