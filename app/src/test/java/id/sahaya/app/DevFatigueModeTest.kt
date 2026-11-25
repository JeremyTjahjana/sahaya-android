package id.sahaya.app

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class DevFatigueModeTest {
    private val day = LocalDate.of(2026, 11, 25)

    @Test
    fun defaultDraftProducesExpectedFatigueScoreAndNightPeakIncreasesIt() {
        val base = devFatigueCalculate(day, DevFatigueDraft())
        assertTrue(base.errors.isEmpty())
        val baseScore = checkNotNull(base.result?.parts?.score)
        assertEquals(41, baseScore)

        val night = devFatigueCalculate(day, DevFatigueDraft(nightPeak = true))
        assertTrue(night.errors.isEmpty())
        val nightScore = checkNotNull(night.result?.parts?.score)
        assertEquals(56, nightScore)
        assertTrue(nightScore > baseScore)
    }

    @Test
    fun heavierDrivingAndLessSleepProduceHigherScore() {
        val light = devFatigueCalculate(
            day,
            DevFatigueDraft(
                sleepText = "22.00", wakeText = "06.00",
                rideHours = "1", rideMinutes = "0",
                hotHours = "0", hotMinutes = "0",
                restMinutes = "30", nightPeak = false,
            ),
        ).result!!.parts.score!!
        val heavy = devFatigueCalculate(
            day,
            DevFatigueDraft(
                sleepText = "02.00", wakeText = "05.00",
                rideHours = "8", rideMinutes = "0",
                hotHours = "4", hotMinutes = "0",
                restMinutes = "0", nightPeak = true,
            ),
        ).result!!.parts.score!!
        assertTrue("Expected heavy ($heavy) > light ($light)", heavy > light)
        assertTrue(heavy >= 65)
    }

    @Test
    fun sleepRecommendationScalesWithFatigueScore() {
        val wake = LocalTime.of(5, 30)
        val low = fatigueSleepRecommendation(20, wake)
        assertEquals(450, low.durationMinutes)
        assertEquals(LocalTime.of(22, 0), low.bedTime)

        val mid = fatigueSleepRecommendation(46, wake)
        assertEquals(480, mid.durationMinutes)
        assertEquals(LocalTime.of(21, 30), mid.bedTime)

        val high = fatigueSleepRecommendation(72, wake)
        assertEquals(540, high.durationMinutes)
        assertEquals(LocalTime.of(20, 30), high.bedTime)
    }
}
