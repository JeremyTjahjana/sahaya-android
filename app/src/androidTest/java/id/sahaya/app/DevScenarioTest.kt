package id.sahaya.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DevScenarioTest {
    @Test fun gpsAndWallDoNotAddWorkOrPersistRealData() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val work=context.getSharedPreferences("work",Context.MODE_PRIVATE)
        val budget=context.getSharedPreferences("provider-limits",Context.MODE_PRIVATE)
        val beforeWork=work.all.toMap(); val beforeBudget=budget.all.toMap()
        val existed=context.getDatabasePath("sahaya-trips.db").exists()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            DevSimulation.setEnabled(context,true)
            DevSimulation.prepareWork(context)
            DevSimulation.advanceWall(context,26)
            DevSimulation.setPosition(context,-6.61,106.824)
            assertEquals(TRIP_REST_MS-60_000,DevSimulation.state.value.workMs)
            assertFalse(DevSimulation.state.value.workDue)
            DevSimulation.advanceWork(context,60_000)
            assertTrue(DevSimulation.state.value.workDue)
            DevSimulation.setEnabled(context,false)
            assertFalse(DevSimulation.handleTap(context,android.content.Intent().setAction(DevNoticeReceiver.OPEN)))
        }
        assertEquals(beforeWork,work.all); assertEquals(beforeBudget,budget.all)
        assertEquals(existed,context.getDatabasePath("sahaya-trips.db").exists())
    }
    @Test fun presetsChangeClosestSyntheticVenue() {
        val a=nearbyPlaces(demoPlaces,PlaceCategory.Food,-6.598,106.804).places.first().place.id
        val b=nearbyPlaces(demoPlaces,PlaceCategory.Food,-6.61,106.824).places.first().place.id
        assertNotEquals(a,b)
    }
}
