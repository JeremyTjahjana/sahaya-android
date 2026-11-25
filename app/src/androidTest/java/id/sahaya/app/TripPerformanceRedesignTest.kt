package id.sahaya.app

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class TripPerformanceRedesignTest {
    @get:Rule val ui = createComposeRule()

    @Test fun zeroRecordedMovementIsDifferentFromNoRecording() {
        ui.setContent { MaterialTheme { Column {
            TripMetricsCard("Menunggu GPS", false, null, null) {}
            TripMetricsCard("GPS aktif", true, 0L, null) {}
        } } }
        ui.onNodeWithText("Belum ada catatan berkendara").assertIsDisplayed()
        ui.onNodeWithText("0 menit").assertIsDisplayed()
        ui.onNodeWithText("Durasi pencatatan aktif").assertDoesNotExist()
    }

    @Test fun summaryCardOpensTheSelectedHistoricalDay() {
        val today = LocalDate.of(2026, 11, 25)
        val selected = today.minusDays(1)
        var opened: LocalDate? = null
        ui.setContent { MaterialTheme {
            TripSummaryCard(selected, today, score = 31, example = false, onSummary = { opened = it })
        } }
        ui.onNodeWithText("Lelah 31/100", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("Lihat Ringkasan · 24 Nov", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithTag("trip-summary").performClick()
        ui.runOnIdle { assertEquals(selected, opened) }
    }
}
