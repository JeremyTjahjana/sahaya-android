package id.sahaya.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BogorPlacesTest {
    private fun place(id: String, lat: Double, category: PlaceCategory = PlaceCategory.Food) =
        BogorPlace(id, id, category, lat, 106.806, null)

    @Test fun resultsFollowDriverAndCategory() {
        val places = listOf(place("a", -6.59), place("b", -6.60), place("shop", -6.595, PlaceCategory.Shop))
        assertEquals(listOf("a", "b"), nearbyPlaces(places, PlaceCategory.Food, -6.59, 106.806).places.map { it.place.id })
        assertEquals(listOf("b", "a"), nearbyPlaces(places, PlaceCategory.Food, -6.60, 106.806).places.map { it.place.id })
        assertEquals("shop", nearbyPlaces(places, PlaceCategory.Shop, -6.60, 106.806).places.single().place.id)
    }

    @Test fun expandsOnlyWhenTwoKilometersAreEmptyAndLimitsResults() {
        val places = (1..12).map { place("$it", -6.56 + it * 0.0001) }
        val result = nearbyPlaces(places, PlaceCategory.Food, -6.59, 106.806)
        assertEquals(5, result.radiusKm)
        assertEquals(10, result.places.size)
        assertTrue(result.places.all { it.meters in 2000.0..5000.0 })
        assertTrue(nearbyPlaces(places, PlaceCategory.Food, -6.72, 106.806).places.isEmpty())
        val near = nearbyPlaces(places + place("near", -6.59), PlaceCategory.Food, -6.59, 106.806)
        assertEquals(2, near.radiusKm)
        assertEquals("near", near.places.single().place.id)
    }
}
