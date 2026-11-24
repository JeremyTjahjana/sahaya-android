package id.sahaya.app
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
class FatigueQaFlowTest {
    @get:Rule val ui=createComposeRule()
    @Test fun editInvalidatesCalculation() {
        ui.setContent { MaterialTheme { FatigueQaForm {} } }
        ui.onNodeWithTag("qa-date").performTextInput("2026-11-24")
        ui.onNodeWithTag("qa-time").performTextInput("18:00")
        ui.onNodeWithTag("qa-calculate").performScrollTo().performClick()
        ui.onNodeWithTag("qa-output").assertExists()
        ui.onNodeWithTag("qa-time").performScrollTo().performTextReplacement("17:00")
        ui.onNodeWithTag("qa-output").assertDoesNotExist()
        ui.onNodeWithTag("qa-preview").performScrollTo().assertIsNotEnabled()
    }
    @Test fun editWeatherByHour() {
        ui.setContent { MaterialTheme { FatigueQaForm {} } }
        ui.onNodeWithTag("qa-weather-date").performScrollTo().performTextInput("2026-11-24")
        ui.onNodeWithTag("qa-weather-2026-11-24-12-t").performScrollTo().performTextInput("32")
        ui.onNodeWithTag("qa-weather-2026-11-24-12-rh").performScrollTo().performTextInput("65")
        ui.onNodeWithTag("qa-weather-date").performScrollTo().performTextReplacement("2026-11-23")
        ui.onNodeWithTag("qa-weather-2026-11-23-12-t").performScrollTo().assertTextContains("Suhu (°C)")
        ui.onNodeWithTag("qa-weather-date").performScrollTo().performTextReplacement("2026-11-24")
        ui.onNodeWithTag("qa-weather-2026-11-24-12-t").performScrollTo().assertTextContains("32")
        ui.onNodeWithTag("qa-weather-2026-11-24-12-rh").performScrollTo().assertTextContains("65")
    }
}
