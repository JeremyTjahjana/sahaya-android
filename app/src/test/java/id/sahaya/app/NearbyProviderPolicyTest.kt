package id.sahaya.app

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class NearbyProviderPolicyTest {
    @Test fun providerCapIsTwoHundredFiftyAttemptsInATrailingHour() {
        val start = Instant.parse("2026-11-23T16:59:59Z").toEpochMilli() // One second before midnight WIB.
        val full = List(PROVIDER_HOURLY_LIMIT - 1) { start } + (start + 1_000)
        assertEquals(full, nextProviderAttempts(full.dropLast(1), start + 1_000))
        assertNull(nextProviderAttempts(full, start + 3_599_999))
        assertEquals(listOf(start + 1_000, start + 3_600_000), nextProviderAttempts(full, start + 3_600_000))
    }

    @Test fun providerClockRollbackDoesNotRestoreBudget() {
        val now = Instant.parse("2026-11-23T08:00:00Z").toEpochMilli()
        assertNull(nextProviderAttempts(listOf(now + 1), now))
    }

    @Test fun nearbyMovementMustExceedAKilometer() {
        assertFalse(nearbyMovementExceeded(120f)) // Crossing a rounded cell boundary is not enough.
        assertFalse(nearbyMovementExceeded(1_000f))
        assertTrue(nearbyMovementExceeded(1_001f))
    }

    @Test fun movementAndCategoryChangesCoalesceUntilPhysicalCompletion() {
        val fence = RequestFence()
        fence.newIntent()
        val running = fence.start()!!
        assertTrue(fence.isCurrent(running))
        fence.newIntent()
        fence.newIntent()
        assertTrue(fence.hasPending)
        assertFalse(fence.isCurrent(running))
        assertNull(fence.start())
        assertFalse(fence.finish(running))
        val latest = fence.start()!!
        assertTrue(fence.finish(latest))
        assertNull(fence.start())
    }

    @Test fun cancellingSearchRejectsCompletionAndDropsPendingIntent() {
        val fence = RequestFence()
        fence.newIntent()
        val running = fence.start()!!
        fence.newIntent()
        fence.cancelFlow()
        assertFalse(fence.isCurrent(running))
        assertFalse(fence.finish(running))
        assertNull(fence.start())
    }
}
