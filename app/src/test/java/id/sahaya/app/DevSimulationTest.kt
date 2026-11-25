package id.sahaya.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevSimulationTest {
    @Test fun idleDoesNotCountAsStoppedBeforeMovement() {
        val sim = SimulationState(enabled = true).advanceStop(600_000, 1_000).tick(1_000_000)
        assertNull(sim.stoppedAtMs)
        assertFalse(sim.stopDue)
    }

    @Test fun simulatedStopBecomesDueExactlyTenMinutesAfterRelease() {
        val sim = SimulationState(enabled = true).move(1f, 0f).release(1_000)
        assertFalse(sim.tick(600_999).stopDue)
        assertTrue(sim.tick(601_000).stopDue)
    }

    @Test fun movementResetsStopClockAndStartsAnotherWindowOnRelease() {
        val stopped = SimulationState(enabled = true).move(1f, 0f).release(1_000).tick(601_000)
        val moving = stopped.move(0f, 1f)
        assertNull(moving.stoppedAtMs)
        assertFalse(moving.stopDue)
        assertTrue(moving.latitude > stopped.latitude)
        assertFalse(moving.release(601_010).tick(1_201_009).stopDue)
    }

    @Test fun fastForwardLeavesFiveSecondsForBackgroundTest() {
        val stopped = SimulationState(enabled = true).move(1f, 0f).release(1_000)
        val nearlyDue = stopped.prepareStopDemo(20_000)
        assertEquals(STOP_MILLIS - 5_000L, nearlyDue.stoppedMs)
        assertFalse(nearlyDue.tick(24_999).stopDue)
        assertTrue(nearlyDue.tick(25_000).stopDue)
    }

    @Test fun sameStopDoesNotCrossTheThresholdTwice() {
        var previous = SimulationState(enabled = true).move(1f, 0f).release(1_000)
        val crossings = listOf(600_999L, 601_000L, 701_000L).count { now ->
            val next = previous.tick(now)
            val crossed = !previous.stopDue && next.stopDue
            previous = next
            crossed
        }
        assertEquals(1, crossings)
    }

    @Test fun workReminderCrossesConfiguredThresholdAndRemainsLatched() {
        val sim = SimulationState(enabled = true, workThresholdMs = 1000)
        assertFalse(sim.advanceWork(999).workDue)
        val due = sim.advanceWork(1_000)
        assertTrue(due.workDue)
        assertTrue(due.advanceWork(1).workDue)
        assertEquals(1_001L, due.advanceWork(1).workMs)
    }

    @Test fun disabledStateDoesNotSimulate() {
        val sim = SimulationState()
        assertEquals(sim, sim.move(1f, 0f).release(0).advanceWork(999_999).tick(999_999))
    }
}
