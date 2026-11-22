package id.sahaya.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceExtrasTest {
    @Test fun parsesRupiahAsWholeNonNegativeAmounts() {
        assertEquals(PlacePrice(0, 15000), parsePlacePrice(" 0 ", "15000"))
        assertEquals(PlacePrice(3000, 3000), parsePlacePrice("3000", "3000"))
    }

    @Test fun sortsKnownPricesFirstAndBreaksPriceTiesByDistance() {
        fun item(id: String, meters: Double) = PlaceDistance(
            BogorPlace(id, id, PlaceCategory.Food, BOGOR_LAT, BOGOR_LON, null), meters
        )
        val items = listOf(item("unknown-far", 80.0), item("upper-high", 1.0), item("tie-far", 40.0),
            item("lowest", 90.0), item("unknown-near", 3.0), item("tie-near", 5.0))
        val prices = mapOf("lowest" to PlacePrice(0, 0), "tie-far" to PlacePrice(1000, 2000),
            "tie-near" to PlacePrice(1000, 2000), "upper-high" to PlacePrice(1000, 3000))
        assertEquals(listOf("lowest", "tie-near", "tie-far", "upper-high", "unknown-near", "unknown-far"),
            sortByPrice(items) { prices[it.id] }.map { it.place.id })
    }

    @Test fun rejectsInvalidOrReversedPrices() {
        for ((min, max) in listOf("" to "5", "5" to "", "6" to "5", "-1" to "5",
            "1.00" to "5", "+1" to "5", "1000" to "99999999999999999999")) {
            assertNull("$min / $max", parsePlacePrice(min, max))
        }
    }
}
