package id.sahaya.app
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.Instant
@RunWith(AndroidJUnit4::class)
class DailyProviderLimitTest {
    @Test fun reopeningPreservesAttemptBudget() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="test-provider-${java.util.UUID.randomUUID()}"
        val prefs=context.getSharedPreferences(name,Context.MODE_PRIVATE)
        try {
            val now=Instant.parse("2026-11-23T00:00:00Z")
            repeat(4) { assertTrue(DailyProviderLimit(prefs).claim(PlaceCall.Nearby,now)) }
            assertFalse(DailyProviderLimit(context.getSharedPreferences(name,Context.MODE_PRIVATE)).claim(PlaceCall.Nearby,now))
            assertEquals(2,prefs.all.size)
        } finally { prefs.edit().clear().commit() }
    }
}
