package id.sahaya.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeTrackingDeviceTest {
    @Test fun homeSaveDoesNotEnableTrackingAndDeletePausesOptedInTracking() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val work = context.getSharedPreferences("work", Context.MODE_PRIVATE)
        val home = context.getSharedPreferences("tracking_home", Context.MODE_PRIVATE)
        val oldWork = work.all.toMap()
        val oldHome = home.all.toMap()
        fun restore(prefs: android.content.SharedPreferences, values: Map<String, *>) {
            val edit = prefs.edit().clear()
            values.forEach { (key, value) ->
                when (value) {
                    is Long -> edit.putLong(key, value)
                    is Boolean -> edit.putBoolean(key, value)
                    is String -> edit.putString(key, value)
                    is Int -> edit.putInt(key, value)
                    is Float -> edit.putFloat(key, value)
                    is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            edit.commit()
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            try {
                work.edit().remove(TRACKING_ENABLED).remove(TRACKING_PAUSED).commit()
                home.edit().clear().commit()
                val value = HomeLocation(0.0, 0.0, "Fixture", true)
                val epoch = TripStore.epoch.get()
                HomeLocationStore.save(context, value)
                assertEquals(value, HomeLocationStore.read(context))
                assertFalse(work.trackingAllowed())
                assertTrue(TripStore.epoch.get() > epoch)
                work.edit().putBoolean(TRACKING_ENABLED, true).commit()
                HomeLocationStore.save(context, null)
                assertNull(HomeLocationStore.read(context))
                assertTrue(work.getBoolean(TRACKING_PAUSED, false))
            } finally {
                restore(work, oldWork)
                restore(home, oldHome)
                HomeGeofencing.sync(context)
            }
        }
    }
}
