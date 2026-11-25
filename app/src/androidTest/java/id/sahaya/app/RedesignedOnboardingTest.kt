package id.sahaya.app

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RedesignedOnboardingTest {
    @get:Rule val ui = createComposeRule()

    @Test fun permissionDisclosurePrecedesChoiceAndSkipDoesNotOptIn() {
        var choices = 0
        var skips = 0
        ui.setContent { MaterialTheme {
            OnboardingPermissionScreen(OnboardingPermissionState(), { choices++ }, {}, {}, {}, {}, {}, { skips++ })
        } }
        ui.onNodeWithText("Langkah 4/5").assertExists()
        ui.onNodeWithText("Rute disimpan di HP.", substring = true).assertExists()
        ui.onNodeWithTag("onboarding-location").assertIsOff()
        ui.onNodeWithText("Lewati dulu").performClick()
        assertEquals(0, choices)
        assertEquals(1, skips)
        ui.onNodeWithTag("onboarding-location").performClick()
        assertEquals(1, choices)
    }

    @Test fun googleResultOnlyCentersMapUntilUserConfirmsTheirOwnPin() {
        val providerPoint = LatLng(-6.60, 106.80)
        val userPoint = LatLng(-6.61, 106.81)
        var searches = 0
        val lookup = object : HomeAddressLookup {
            override suspend fun search(query: String): List<HomeAddressSuggestion> {
                searches++
                assertEquals("Jalan Uji", query)
                return listOf(HomeAddressSuggestion("id-1", "Hasil alamat uji"))
            }
            override suspend fun locate(suggestion: HomeAddressSuggestion) = providerPoint
        }
        var cameraTarget: LatLng? = null
        var saved: HomeLocation? = null
        ui.setContent { MaterialTheme {
            HomeAddressScreen({}, { saved = it }, lookup, null) { modifier, target, _, choose ->
                cameraTarget = target
                Box(modifier) { TextButton(onClick = { choose(userPoint) }) { Txt("Pilih titik uji") } }
            }
        } }
        ui.onNodeWithText("Langkah 5/5").assertExists()
        ui.onNodeWithTag("home-address-query").performTextInput("Jalan Uji")
        ui.runOnIdle { assertEquals(0, searches) }
        ui.onNodeWithContentDescription("Cari dengan Google").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Hasil alamat uji").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Hasil alamat uji").performClick()
        ui.waitUntil(5_000) { cameraTarget == providerPoint }
        ui.onNodeWithText("Konfirmasi pin rumah").assertDoesNotExist()
        ui.onNodeWithTag("home-exit-toggle").assertIsNotEnabled()
        ui.onNodeWithText("Pilih titik uji").performClick()
        ui.onNodeWithText("Konfirmasi pin rumah").performScrollTo().performClick()
        ui.onNodeWithTag("home-exit-toggle").performScrollTo().performClick()
        ui.onNodeWithText("Simpan & Selesai").performScrollTo().performClick()
        assertEquals(HomeLocation(userPoint.latitude, userPoint.longitude, "", true), saved)
    }
}
