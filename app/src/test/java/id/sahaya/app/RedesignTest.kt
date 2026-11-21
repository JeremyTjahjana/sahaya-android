package id.sahaya.app

import org.junit.Assert.*
import org.junit.Test

class RedesignTest {
    @Test fun nicknameRequiresNonWhitespace() {
        assertFalse(ProfileDraft(name = "   ").canAdvance(1))
        assertTrue(ProfileDraft(name = "Budi").canAdvance(1))
    }
    @Test fun optionalAgeAndLocationDoNotBlock() {
        assertTrue(ProfileDraft().canAdvance(2))
        assertTrue(ProfileDraft().canAdvance(7))
    }
    @Test fun scheduleAcceptsOvernightButNotEqualOrInvalidTimes() {
        assertTrue(ProfileDraft(start = "22:00", end = "02:00").canAdvance(6))
        assertFalse(ProfileDraft(start = "07:00", end = "07:00").canAdvance(6))
        assertFalse(ProfileDraft(start = "29:00").canAdvance(6))
        assertFalse(ProfileDraft(days = 0).canAdvance(6))
    }
    @Test fun appChoiceSupportsMultipleIndependentSelections() {
        val draft = ProfileDraft().toggleApp(1).toggleApp(2)
        assertEquals(3, draft.apps)
        assertTrue(draft.canAdvance(3))
        assertEquals(2, draft.toggleApp(1).apps)
    }
    @Test fun relevantNewsIsExplicitAndCanBeOff() {
        assertNull(localHeadline(false, "Kota Bogor"))
        assertNull(localHeadline(true, "Bandung"))
        assertNotNull(localHeadline(true, "Kota Bogor"))
    }
}
