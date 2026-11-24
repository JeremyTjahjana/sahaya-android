package id.sahaya.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import java.time.Instant
class FatigueFlowTest {
    @get:Rule val ui=createComposeRule()
    @Test fun qaEntryPrivate() {
        ui.setContent { MaterialTheme { FatigueQaEntry(false) } }
        if (BuildConfig.FATIGUE_QA) ui.onNodeWithTag("qa-entry").assertExists()
        else ui.onNodeWithTag("qa-entry").assertDoesNotExist()
    }
    @Test fun badgeUsesSameScaleAndMissingState() {
        val at=Instant.parse("2026-11-24T11:00:00Z")
        ui.setContent { MaterialTheme { FatigueScoreBadge(fatigueScore(FatigueInput(at))) {} } }
        ui.onNodeWithText("Skor lelah —").assertExists()
        ui.onNodeWithText("Data belum lengkap").assertExists()
        ui.onNodeWithText("Skor lelah 0/100").assertDoesNotExist()
    }
}
