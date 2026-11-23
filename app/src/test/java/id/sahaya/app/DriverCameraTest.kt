package id.sahaya.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriverCameraTest {
    @Test fun firstLocationZoomsToDriver() {
        assertEquals(16f, driverCameraZoom(centered = false, currentZoom = 14f, hasRoute = false, gesturing = false))
    }

    @Test fun subsequentLocationKeepsDriverChosenZoom() {
        assertEquals(12f, driverCameraZoom(centered = true, currentZoom = 12f, hasRoute = false, gesturing = false))
    }

    @Test fun recordedRouteTakesPriorityOverDriver() {
        assertNull(driverCameraZoom(centered = false, currentZoom = 14f, hasRoute = true, gesturing = false))
    }

    @Test fun cameraDoesNotFightActiveGestures() {
        assertNull(driverCameraZoom(centered = true, currentZoom = 14f, hasRoute = false, gesturing = true))
    }
}
