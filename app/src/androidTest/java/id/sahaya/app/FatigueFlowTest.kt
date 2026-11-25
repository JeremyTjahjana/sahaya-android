package id.sahaya.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class FatigueFlowTest {
    @get:Rule val ui = createComposeRule()
    private val at = Instant.parse("2025-11-23T11:00:00Z")
    private val missing = fatigueScore(FatigueInput(at))
    private val result = missing.copy(parts = FatigueParts(10.0, 10.0, 0.0, 8.0, 8.0, 10.0),
        sleepMinutes = 330.0, rideMinutes = 360.0, hotMinutes = 105.0, missing = emptySet())

    @Test fun qaEntryPrivate() {
        ui.setContent { MaterialTheme { FatigueQaEntry(false) } }
        if (BuildConfig.FATIGUE_QA) ui.onNodeWithTag("qa-entry").assertExists()
        else ui.onNodeWithTag("qa-entry").assertDoesNotExist()
    }

    @Test fun missingScoreIsNotAZeroReading() {
        ui.setContent { MaterialTheme { FatigueScoreBadge(missing) {} } }
        ui.onNodeWithText("Data belum lengkap", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("0/100", useUnmergedTree = true).assertDoesNotExist()
        ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun badgeShowsProportionalScoreAndOpensPanel() {
        val opened = mutableStateOf(false)
        ui.setContent { MaterialTheme {
            FatigueScoreBadge(result, example = true, open = { opened.value = true })
            if (opened.value) FatigueDetailSheet(result, example = true,
                close = { opened.value = false }, summary = {})
        } }
        ui.onNodeWithText("Contoh", useUnmergedTree = true).assertIsDisplayed()
        ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo(46f, 0f..100f)), useUnmergedTree = true).assertExists()
        ui.onNodeWithTag("fatigue-badge").performClick()
        ui.onNodeWithText("Skor lelah sekarang").assertIsDisplayed()
    }

    @Test fun panelKeepsCalculationDetailsCollapsedAndPreservesSummaryAction() {
        var openedSummary = false
        val rest = FatigueBreak("rest", FatigueSpan(at.minusSeconds(1800), at), at)
        ui.setContent { MaterialTheme {
            FatigueDetailSheet(result, listOf(rest), close = {}, summary = { openedSummary = true })
        } }
        ui.onNodeWithText("Rehat terkonfirmasi: 30 mnt").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Indeks prototipe", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Cara skor dihitung").performScrollTo().performClick()
        ui.onNodeWithText("Indeks prototipe", substring = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Lihat ringkasan hari ini").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(true, openedSummary) }
    }

    @Test fun historicalSummaryShowsOnlySavedPointsForThatWibDate() {
        val selected = LocalDate.of(2025, 11, 22)
        val savedAt = Instant.parse("2025-11-22T09:15:00Z")
        val snapshots = listOf(FatigueSnapshotRow(savedAt.toEpochMilli(), FATIGUE_VERSION, 31, "dicatat"),
            FatigueSnapshotRow(at.toEpochMilli(), FATIGUE_VERSION, 46, "dicatat"))
        ui.setContent { MaterialTheme {
            FatigueDailyScreen(selected, result, recordedMinutes = 360.0, snapshots = snapshots,
                dayRideMinutes = 30.0, back = {})
        } }
        ui.onNodeWithText("Berkendara tercatat: 30 mnt").assertIsDisplayed()
        ui.onNodeWithText("16.15 · 31/100").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("18.00 · 46/100").assertDoesNotExist()
        ui.onNodeWithText("Rencana tidur malam ini").assertDoesNotExist()
    }

    @Test fun sleepPlanStartsCollapsedAndNoEmptyTimelineIsDrawn() {
        ui.setContent { MaterialTheme { FatigueDailyScreen(LocalDate.now(FATIGUE_WIB), null) {} } }
        ui.onNodeWithText("Perubahan yang penting").assertDoesNotExist()
        ui.onNodeWithText("Jam bangun besok (HH:mm)").assertDoesNotExist()
        ui.onNodeWithText("Atur jam bangun besok").performScrollTo().performClick()
        ui.onNodeWithText("Jam bangun besok (HH:mm)").performScrollTo().assertIsDisplayed()
    }
}
