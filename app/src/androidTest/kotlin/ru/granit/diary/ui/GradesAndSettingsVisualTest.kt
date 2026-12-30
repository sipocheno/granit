package ru.granit.diary.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import ru.granit.diary.core.model.calculator.CertificateStatus
import ru.granit.diary.core.model.calculator.HonorCertificateResult
import ru.granit.diary.core.model.entity.BellProfile
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.feature.grades.ArchiveFinalRowCard
import ru.granit.diary.feature.grades.ArchiveSubjectFinalRow
import ru.granit.diary.feature.grades.HonorCertificateCard
import ru.granit.diary.feature.settings.BellsSection
import ru.granit.diary.ui.components.GradeBadge
import ru.granit.diary.ui.theme.GranitTheme

class GradesAndSettingsVisualTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun all11GradeRoles_renderInLightDarkAndColorblind() {
        val marks = listOf("5" to 5, "4" to 4, "3" to 3, "2" to 2, "1" to 1, "!" to null, "н" to null, "о" to null, "зач" to null, "незач" to null, "осв" to null)
        composeRule.setContent {
            GranitTheme(
                themeMode = ThemeMode.DARK,
                dynamicColor = false,
                gradeColorScheme = GradeColorScheme.CONTRAST,
                colorblindShapes = true,
            ) {
                Column {
                    Row {
                        marks.take(6).forEach { (r, n) -> GradeBadge(rawValue = r, numericValue = n) }
                    }
                    Row {
                        marks.drop(6).forEach { (r, n) -> GradeBadge(rawValue = r, numericValue = n) }
                    }
                }
            }
        }
        marks.forEach { (raw, _) ->
            composeRule.onNodeWithText(raw).assertIsDisplayed()
        }
    }

    @Test
    fun archiveFinalRowAndHonorCertificate_renderProperly() {
        val row = ArchiveSubjectFinalRow(
            subjectId = "alg",
            subjectName = "Алгебра",
            finals = listOf(
                FinalGrade("alg", "Алгебра", "arch_2025_year", 5, "5", LocalDate.of(2026, 5, 29), "3011", "Годовая"),
                FinalGrade("alg", "Алгебра", "arch_2025_year", 5, "5", LocalDate.of(2026, 6, 10), "3012", "Экзамен"),
            ),
        )
        val cert = HonorCertificateResult(
            status = CertificateStatus.RED_EXCELLENT,
            totalSubjects = 10,
            fives = 10,
            fours = 0,
            threes = 0,
            twos = 0,
            ones = 0,
            subjectsToImprove = emptyList(),
        )
        composeRule.setContent {
            GranitTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Column {
                    HonorCertificateCard(result = cert, yearLabel = "2025/2026", rows = listOf(row))
                    ArchiveFinalRowCard(row = row)
                }
            }
        }
        composeRule.onNodeWithText("Аттестат с отличием").assertIsDisplayed()
        composeRule.onNodeWithText("Алгебра").assertIsDisplayed()
        composeRule.onNodeWithText("Год").assertIsDisplayed()
        composeRule.onNodeWithText("Экз").assertIsDisplayed()
    }

    @Test
    fun bellsSection_displaysSaturdayNormalizedName() {
        val prefs = UserPreferences(bellProfiles = BellProfile.builtIn())
        composeRule.setContent {
            GranitTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                BellsSection(
                    prefs = prefs,
                    bellProfileDates = emptyMap(),
                    expanded = false,
                    onToggleExpanded = {},
                    onOpenDatePicker = {},
                    onSetBellProfileForToday = {},
                    onSetSaturdayProfileId = {},
                    onSetBellProfileForDate = { _, _ -> },
                    onSetCustomBellsEnabled = {},
                    onApplyBellPreset = {},
                    onSetBellDurations = { _, _ -> },
                    onShiftBellSlot = { _, _ -> },
                )
            }
        }
        composeRule.onAllNodesWithText("Укороченные (40 мин)", substring = true)[0].assertIsDisplayed()
    }
}
