package id.sahaya.app
import org.junit.Assert.assertEquals
import org.junit.Test
class FatigueVariantTest {
    @Test fun excludesPrivateFlagByDefault() {
        assertEquals(System.getProperty("fatigue.qa").toBoolean(), BuildConfig.FATIGUE_QA)
    }
}
