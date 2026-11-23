package id.sahaya.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceRankingTest {
    @Test fun rupiahBeforeLevelBeforeUnknown() {
        val list = listOf(
            RankedPlace("unknown", 10.0, null, null), RankedPlace("level", 11.0, null, 1),
            RankedPlace("mahal", 20.0, RupiahRange(20000, 30000), 2),
            RankedPlace("murah", 90.0, RupiahRange(12000, null), 1),
        )
        assertEquals(listOf("murah", "mahal", "level", "unknown"), rankedPlaces(list, true).map { it.id })
        assertEquals(listOf("unknown", "level", "mahal", "murah"), rankedPlaces(list, false).map { it.id })
    }
    @Test fun rejectsForeignMoney() {
        assertNull(rupiahRange(MoneyInput("USD", 1, 0), null))
        assertNull(rupiahRange(MoneyInput("IDR", 5000, 0), MoneyInput("IDR", 4000, 0)))
    }
    @Test fun restSuggestionsUseOneBatchWithoutDuplicatingNearest() {
        val nearest = RankedPlace("a", 10.0, RupiahRange(8000, 9000), 1)
        val next = RankedPlace("b", 20.0, null, null)
        val cheap = RankedPlace("c", 40.0, RupiahRange(5000, 7000), 1)
        val tail = RankedPlace("d", 50.0, null, null)
        assertEquals(listOf("a", "c", "b"), restSuggestions(listOf(tail, cheap, next, nearest)).map { it.id })
        assertEquals(listOf("a", "b"), restSuggestions(listOf(nearest, next)).map { it.id })
    }
}
