package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class MigrationPolicyTest {
    private val schedule = WorkSchedule(setOf(DayOfWeek.MONDAY), LocalTime.of(7,0), LocalTime.of(17,0))
    private fun at(time: String) = Instant.parse("2026-11-23T${time}Z")
    @Test fun prepBoundariesAndLateDelivery() {
        val shift = schedule.windowAt(at("00:00:00"))!!
        assertEquals(listOf("2026-11-22T23:30:00Z", "2026-11-22T23:55:00Z"), prepMoments(shift).map { it.at.toString() })
        assertNull(duePrep(shift, Instant.parse("2026-11-22T23:29:59Z")))
        assertEquals(PrepLead.Thirty, duePrep(shift, Instant.parse("2026-11-22T23:30:00Z"))?.lead)
        assertEquals(PrepLead.Five, duePrep(shift, Instant.parse("2026-11-22T23:56:00Z"))?.lead)
        assertNull(duePrep(shift, shift.start))
        assertEquals(shift.start.plusSeconds(7*86400), nextPrepShift(schedule, shift.start)?.start)
    }
    @Test fun overnightUsesStartDayAndExclusiveEnd() {
        val overnight = schedule.copy(start = LocalTime.of(22,0), end = LocalTime.of(4,0))
        assertNotNull(overnight.windowAt(Instant.parse("2026-11-23T20:59:59Z")))
        assertNull(overnight.windowAt(Instant.parse("2026-11-23T21:00:00Z")))
        assertNull(overnight.windowAt(Instant.parse("2026-11-22T20:00:00Z")))
    }
    @Test fun quotaRolloverAndClockRollback() {
        val day = LocalDate.of(2026,11,23)
        assertNull(nextProviderCount(day, PlaceCall.Nearby.limit, day, PlaceCall.Nearby))
        assertEquals(1, nextProviderCount(day, PlaceCall.Nearby.limit, day.plusDays(1), PlaceCall.Nearby))
        assertNull(nextProviderCount(day, 1, day.minusDays(1), PlaceCall.Detail))
    }
    @Test fun staleRequestsCannotOverwriteNextCategory() {
        val fence = RequestFence()
        fence.newIntent(); val a = fence.start()!!
        fence.newIntent(); assertNull(fence.start()); assertFalse(fence.finish(a))
        val b = fence.start()!!; assertTrue(fence.finish(b))
        fence.newIntent(); val c = fence.start()!!; fence.cancelFlow(); assertFalse(fence.finish(c))
    }
    @Test fun wallClockAndGpsNeverAdvanceWork() {
        val c = DevClock(at("00:00:00"), TRIP_REST_MS - 60_000)
        assertEquals(c.workMs, c.advanceWall(60).workMs)
        assertFalse(c.advanceWork(59_999).offerRest)
        val crossed = c.advanceWork(60_000)
        assertTrue(crossed.offerRest); assertFalse(crossed.clock.advanceWork(3600_000).offerRest)
    }
    @Test fun rainThroughoutShiftAndStaleness() {
        val shift = schedule.windowAt(at("00:00:00"))!!
        val slot = BmkgSlot(at("08:00:00"), 32, "Hujan ringan", at("00:00:00"))
        assertEquals(slot.at, prepAdvice(shift, at("00:00:00"), listOf(slot)).rainAt)
        assertNull(prepAdvice(shift.copy(end=at("07:00:00")), at("00:00:00"), listOf(slot)).rainAt)
        assertNull(prepAdvice(shift, at("00:00:00"), listOf(slot.copy(label="Tidak hujan"))).rainAt)
        assertFalse(prepAdvice(shift, at("00:00:00"), listOf(slot.copy(issuedAt=at("00:00:00").minusSeconds(19*3600)))).hasFreshForecast)
    }
    @Test fun startRequiresFreshEventAndExplicitResumeAfterStop() {
        val f = readyStart()
        assertEquals(StartDecision.Start, trackingStart(f))
        assertEquals(StartDecision.Blocked, trackingStart(f.copy(eventAgeMs=60_001)))
        assertEquals(StartDecision.Blocked, trackingStart(f.copy(eventAgeMs=-1)))
        assertEquals(StartDecision.AskForTap, trackingStart(f.copy(backgroundLocation=false)))
        assertEquals(StartDecision.Blocked, trackingStart(f.copy(inShift=false)))
        assertEquals(StartDecision.Blocked, trackingStart(f.copy(activityRecognition=false)))
        assertEquals(StartDecision.Blocked, trackingStart(f.copy(paused=true)))
        assertEquals(StartDecision.Blocked, trackingStart(f.copy(origin=StartOrigin.Visible, activityVisible=true, paused=true)))
        assertEquals(StartDecision.Blocked, trackingStart(f.copy(origin=StartOrigin.Visible, activityVisible=false)))
    }
    private fun readyStart() = StartFacts(StartOrigin.VehicleEvent, enabled=true, paused=false,
        inShift=true, active=false, activityVisible=false, playServices=true, precise=true,
        locationEnabled=true, notificationsEnabled=true, activityRecognition=true, backgroundLocation=true, eventAgeMs=60_000)

    @Test fun enabledVisibleStartDoesNotRequireScheduleOrBackgroundPermissions() {
        val facts = readyStart().copy(origin=StartOrigin.Visible, inShift=false, activityVisible=true,
            activityRecognition=false, backgroundLocation=false, eventAgeMs=null)
        assertEquals(StartDecision.Start, trackingStart(facts))
        assertEquals(StartDecision.Blocked, trackingStart(facts.copy(active=true)))
    }
    @Test fun permissionNeverSubstitutesForTheAppSwitch() {
        val facts = readyStart().copy(activityVisible=true)
        for (origin in StartOrigin.entries) {
            assertEquals(StartDecision.Blocked, trackingStart(facts.copy(origin=origin, enabled=false)))
            assertEquals(StartDecision.Blocked, trackingStart(facts.copy(origin=origin, precise=false)))
            assertEquals(StartDecision.Blocked, trackingStart(facts.copy(origin=origin, notificationsEnabled=false)))
        }
    }
    @Test fun badFixGapAndOutOfOrderNeverAddWork() {
        fun fix(t: Long) = TripFix(t,t,0.0,0.0,5f,"2026-11-23")
        val a = captureStep(CaptureState(),fix(1000),1000,true){_,_->0.0}.next
        assertEquals(a, captureStep(a,fix(1000),1000,true){_,_->0.0}.next)
        assertEquals(0, captureStep(a,fix(100_000),100_000,true){_,_->0.0}.next.activeMs)
        val invalid = captureStep(a,fix(2000).copy(lat=Double.NaN),2000,true){_,_->0.0}.next
        assertEquals(0, captureStep(invalid,fix(3000),3000,true){_,_->0.0}.next.activeMs)
    }
    @Test fun airRejectsInvalidFutureAndStaleValues() {
        val now=at("12:00:00")
        val valid=BmkgPmSample("Cibeureum",12.0,now.minusSeconds(6*3600-1),now,"µg/m³")
        assertEquals(PmState.Available,pmState(valid,now))
        assertEquals(PmState.Stale,pmState(valid.copy(measuredAt=now.minusSeconds(6*3600)),now))
        assertEquals(PmState.Unavailable,pmState(valid.copy(concentration=Double.NaN),now))
        assertEquals(PmState.Unavailable,pmState(valid.copy(measuredAt=now.plusSeconds(1)),now))
        assertEquals(PmState.Unavailable,pmState(null,now))
    }
    @Test fun prepCanStartOnPreviousCalendarDay() {
        val schedule=schedule.copy(start=LocalTime.of(0,10),end=LocalTime.of(4,0))
        val shift=schedule.windowAt(Instant.parse("2026-11-22T17:10:00Z"))!!
        assertEquals("2026-11-22T16:40:00Z",prepMoments(shift).first().at.toString())
    }
    @Test fun invalidFixDoesNotBridgeEvenIfTimeGapIsShort() {
        fun fix(t: Long)=TripFix(t,t,0.0,0.0,5f,"2026-11-23")
        val a=captureStep(CaptureState(),fix(1000),1000,true){_,_->0.0}.next
        val b=captureStep(a,fix(2000).copy(accuracy=Float.NaN),2000,true){_,_->0.0}.next
        val c=captureStep(b,fix(3000),3000,true){_,_->0.0}.next
        assertEquals(0L,c.activeMs); assertEquals(a.segment+1,c.segment)
    }

    @Test fun editedWallClockInterruptsCapture() {
        assertTrue(wallClockStable(1000,500,11000,10500))
        assertFalse(wallClockStable(1000,500,3_611_000,10500))
        assertFalse(wallClockStable(1000,500,11000,0))
    }

}
