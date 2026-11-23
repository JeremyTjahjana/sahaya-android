package id.sahaya.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RollingProviderLimitTest {
    @Test fun storedPlacesBudgetSurvivesNewLimiterAndDoesNotAffectAir() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "provider-test-${UUID.randomUUID()}"
        val now = Instant.parse("2026-11-23T08:00:00Z").toEpochMilli()
        try {
            val limiter = RollingProviderLimit(context.getSharedPreferences(name, Context.MODE_PRIVATE))
            repeat(50) { assertTrue(limiter.claim(ProviderApi.Places) { now }) }
            val reopened = RollingProviderLimit(context.getSharedPreferences(name, Context.MODE_PRIVATE))
            assertFalse(reopened.claim(ProviderApi.Places) { now + 3_599_999 })
            assertTrue(reopened.claim(ProviderApi.Air) { now + 3_599_999 })
            assertTrue(reopened.claim(ProviderApi.Places) { now + 3_600_000 })
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}
