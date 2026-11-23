package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test

class RestCommunityTest {
    private val point = RestPoint(-6.59, 106.80)
    private val payload = RestPayload("Warung pilot", PlaceCategory.Food, point,
        setOf(RestFacility.Toilet, RestFacility.Shade), null, "Bangku teduh")

    @Test fun publicFieldsContainOnlyPlaceData() {
        assertEquals(setOf("name", "category", "lat", "lon", "facilities", "priceMin", "priceMax", "note"), payload.fields().keys)
        assertEquals(listOf("shade", "toilet"), payload.fields()["facilities"])
        assertNull(payload.fields()["priceMin"])
        assertEquals(payload, RestPayload.parse(payload.fields()))
    }

    @Test fun validPublicPointAndOptionalPrice() {
        assertFalse(payload.copy(point = RestPoint(Double.NaN, 106.8)).valid)
        assertFalse(payload.copy(name = "   ").valid)
        assertFalse(payload.copy(price = PlacePrice(1000, 500)).valid)
        assertFalse(payload.copy(price = PlacePrice(0, REST_PRICE_LIMIT + 1)).valid)
        assertTrue(payload.copy(price = PlacePrice(0, 0)).valid)
    }

    @Test fun localEligibilityCannotCountAuthorRepeatedReviewerOrSixthVote() {
        val item = RestProposal("test", payload, "author", setOf("a", "b", "c", "d"))
        assertFalse(item.canConfirm("author"))
        assertFalse(item.canConfirm("a"))
        assertTrue(item.canConfirm("e"))
        assertFalse(item.copy(voters = item.voters + "e").canConfirm("f"))
    }
}
