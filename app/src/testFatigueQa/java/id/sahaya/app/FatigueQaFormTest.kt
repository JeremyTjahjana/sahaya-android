package id.sahaya.app

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class FatigueQaFormTest {
    private val day = LocalDate.of(2026, 11, 25)
    private val defaults = QaDraft()
    private fun score(draft: QaDraft) = checkNotNull(qaCalculate(day, draft).result)

    @Test fun presetProduces41FromAllSixInputs() {
        val result = score(defaults)
        assertEquals(41, result.parts.score)
        assertEquals(315.0, result.sleepMinutes!!, 0.0)
        assertEquals(735.0, result.awakeMinutes!!, 0.0)
        assertEquals(260.0, result.rideMinutes!!, 0.0)
        assertEquals(105.0, result.hotMinutes!!, 0.0)
        assertEquals(60.0, result.recentLoadMinutes!!, 0.0)
        assertEquals(40.665857, result.parts.total!!, 0.001)
        assertTrue(result.missing.isEmpty())
    }

    @Test fun riskyClockCategoriesChangeOnlyClockPoints() {
        val base = score(defaults)
        for ((clock, expected) in listOf(QaClock.EARLY to 49, QaClock.NIGHT to 56, QaClock.AFTERNOON to 46)) {
            val result = score(defaults.copy(clock = clock))
            assertEquals(expected, result.parts.score)
            assertEquals(base, result.copy(parts = result.parts.copy(clock = base.parts.clock)))
        }
    }

    @Test fun restCreditsOnlyShortLoad() {
        val withRest = score(defaults)
        val withoutRest = score(defaults.copy(rest = "0"))
        assertEquals(45, withoutRest.parts.score)
        assertEquals(120.0, withoutRest.recentLoadMinutes!!, 0.0)
        assertEquals(withRest, withoutRest.copy(recentLoadMinutes = withRest.recentLoadMinutes,
            parts = withoutRest.parts.copy(rideShort = withRest.parts.rideShort)))
    }

    @Test fun explicitZeroIsKnownWithoutAnyWeatherCoverage() {
        val noHeat = score(defaults.copy(hot = QaDuration("0", "0")))
        assertEquals(0.0, noHeat.parts.heat!!, 0.0)
        assertEquals(0.0, noHeat.hotMinutes!!, 0.0)
        assertEquals(31, noHeat.parts.score)
        val noRide = score(defaults.copy(ride = QaDuration("0", "0"), hot = QaDuration("0", "0")))
        assertEquals(0.0, noRide.rideMinutes!!, 0.0)
        assertEquals(0.0, noRide.recentLoadMinutes!!, 0.0)
        assertEquals(18, noRide.parts.score)
        assertTrue(noRide.missing.isEmpty())
    }

    @Test fun picksLatestSleepBeforeWakeAndClipsToRollingDay() {
        val overnight = score(defaults.copy(sleep = LocalTime.of(22, 30)))
        assertEquals(435.0, overnight.sleepMinutes!!, 0.0)
        assertEquals(Instant.parse("2026-11-25T11:00:00Z"), overnight.at)
        val afterCutoff = score(defaults.copy(sleep = LocalTime.of(17, 30), wake = LocalTime.of(19, 0)))
        assertEquals(60.0, afterCutoff.sleepMinutes!!, 0.0)
        assertEquals(1380.0, afterCutoff.awakeMinutes!!, 0.0)
        val exactlyCutoff = score(defaults.copy(wake = LocalTime.of(18, 0)))
        assertEquals(0.0, exactlyCutoff.awakeMinutes!!, 0.0)
    }

    @Test fun rejectsMalformedComponentsAndImpossibleTotals() {
        fun invalid(field: QaField, draft: QaDraft) {
            val parsed = qaCalculate(day, draft)
            assertNull(parsed.result)
            assertTrue(parsed.errors.toString(), field in parsed.errors)
        }
        invalid(QaField.WAKE, defaults.copy(wake = defaults.sleep))
        for (duration in listOf(QaDuration("-1", "0"), QaDuration("4", "60"), QaDuration("24", "1"),
            QaDuration("2147483647", "0"), QaDuration("99999999999999", "0"), QaDuration("", "0"))) {
            invalid(QaField.RIDE, defaults.copy(ride = duration))
        }
        invalid(QaField.HOT, defaults.copy(hot = QaDuration("4", "21")))
        invalid(QaField.REST, defaults.copy(rest = "-1"))
        invalid(QaField.REST, defaults.copy(rest = "2147483647"))
        invalid(QaField.REST, defaults.copy(rest = "99999999999999"))
        invalid(QaField.REST, defaults.copy(rest = "1181"))
        val boundary = score(defaults.copy(ride = QaDuration("24", "0"), hot = QaDuration("24", "0"), rest = "0"))
        assertEquals(1440.0, boundary.rideMinutes!!, 0.0)
        assertEquals(1440.0, boundary.hotMinutes!!, 0.0)
        assertEquals(0.0, score(defaults.copy(ride = QaDuration("0", "0"), hot = QaDuration("0", "0"), rest = "1440")).recentLoadMinutes!!, 0.0)
    }

    @Test fun onlyValidApplyReplacesResultAndResetOnlyRestoresDraft() {
        val session = QaSession(day)
        assertEquals(41, session.applied.parts.score)
        session.draft = defaults.copy(rest = "0")
        assertEquals(41, session.applied.parts.score)
        assertTrue(session.apply())
        assertEquals(45, session.applied.parts.score)
        session.draft = defaults.copy(rest = "-1")
        assertFalse(session.apply())
        assertEquals(45, session.applied.parts.score)
        session.resetDraft()
        assertEquals(defaults, session.draft)
        assertEquals(45, session.applied.parts.score)
        assertTrue(session.apply())
        assertEquals(41, session.applied.parts.score)
    }

    @Test fun keepsDraftForSameDayAndStartsNewFixtureOnlyOnNewDayEntry() {
        val session = QaSession(day)
        val tomorrow = day.plusDays(1)
        session.draft = defaults.copy(rest = "0")
        session.apply()
        session.open(day)
        assertEquals("0", session.draft.rest)
        assertNull(session.appliedFor(tomorrow))
        session.open(tomorrow)
        assertEquals(defaults, session.draft)
        assertNull(session.appliedFor(day))
        assertEquals(41, session.appliedFor(tomorrow)?.parts?.score)
    }
    @Test fun invalidRawClockIsRetainedAndCannotApply() {
        val session = QaSession(day)
        session.draft = defaults.copy(sleepText="oops", wakeText="25:00")
        val calculation = qaCalculate(day, session.draft)
        assertNull(calculation.result)
        assertTrue(QaField.SLEEP in calculation.errors)
        assertTrue(QaField.WAKE in calculation.errors)
        assertFalse(session.apply())
        assertEquals(41, session.applied.parts.score)
        session.resetDraft()
        assertTrue(session.apply())
    }
}
