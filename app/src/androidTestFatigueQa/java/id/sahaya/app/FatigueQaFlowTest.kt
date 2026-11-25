package id.sahaya.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test

class FatigueQaFlowTest {
    @get:Rule val ui = createComposeRule()

    @Test fun draftPreviewDoesNotApplyUntilTapped() {
        val session = QaSession(LocalDate.of(2026, 11, 25))
        ui.setContent {
            MaterialTheme {
                var open by remember { mutableStateOf(true) }
                if (open) FatigueQaForm(session) { open = false }
                else Text("${session.applied.parts.score}/100", Modifier.testTag("applied-score"))
            }
        }
        ui.onNodeWithTag("qa-output").assertTextEquals("41 / 100")
        ui.onNodeWithTag("qa-rest").performScrollTo().performTextReplacement("0")
        ui.onNodeWithTag("qa-output").performScrollTo().assertTextEquals("45 / 100")
        ui.runOnIdle { org.junit.Assert.assertEquals(41, session.applied.parts.score) }
        ui.onNodeWithTag("qa-apply").performScrollTo().performClick()
        ui.onNodeWithTag("applied-score").assertTextEquals("45/100")
    }

    @Test fun invalidFieldBlocksApplyAndResetRestoresPreviewWithoutChangingApplied() {
        val session = QaSession(LocalDate.of(2026, 11, 25)).apply {
            draft = draft.copy(rest = "0")
            apply()
        }
        ui.setContent { MaterialTheme { FatigueQaForm(session) {} } }
        ui.onNodeWithTag("qa-rest").performScrollTo().performTextReplacement("")
        ui.onNodeWithTag("qa-apply").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithTag("qa-reset").performScrollTo().performClick()
        ui.onNodeWithTag("qa-output").performScrollTo().assertTextEquals("41 / 100")
        ui.runOnIdle { org.junit.Assert.assertEquals(45, session.applied.parts.score) }
    }

    @Test fun clockSelectionUpdatesPreviewWithoutChangingApplied() {
        val session = QaSession(LocalDate.of(2026, 11, 25))
        ui.setContent { MaterialTheme { FatigueQaForm(session) {} } }
        ui.onNodeWithTag("qa-clock").performScrollTo().performClick()
        ui.onNodeWithText("02.00–06.00 WIB").performClick()
        ui.onNodeWithTag("qa-output").performScrollTo().assertTextEquals("56 / 100")
        ui.runOnIdle { org.junit.Assert.assertEquals(41, session.applied.parts.score) }
    }
}
