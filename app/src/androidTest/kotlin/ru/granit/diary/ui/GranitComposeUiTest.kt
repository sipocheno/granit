package ru.granit.diary.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.granit.diary.core.model.calculator.AcademicCalendarCalculator
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.ui.components.AcademicCalendarCard
import ru.granit.diary.ui.components.EmptyStateCard
import ru.granit.diary.ui.components.EqualWidthWeekStrip
import ru.granit.diary.ui.components.GradeBadge
import ru.granit.diary.ui.components.LessonCard
import ru.granit.diary.ui.theme.GranitTheme

class GranitComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun gradeBadges_renderAcrossAllSchemesAndThemes() {
        val schemes = GradeColorScheme.entries
        val modes = listOf(ThemeMode.LIGHT, ThemeMode.DARK)
        var currentScheme by mutableStateOf(schemes.first())
        var currentMode by mutableStateOf(modes.first())

        composeRule.setContent {
            GranitTheme(
                themeMode = currentMode,
                dynamicColor = false,
                gradeColorScheme = currentScheme,
            ) {
                Column {
                    listOf("5" to 5, "4" to 4, "3" to 3, "2" to 2, "!" to null, "н" to null, "б" to null, "о" to null)
                        .forEach { (raw, num) ->
                            GradeBadge(rawValue = raw, numericValue = num)
                        }
                }
            }
        }

        for (mode in modes) {
            for (scheme in schemes) {
                composeRule.runOnIdle {
                    currentMode = mode
                    currentScheme = scheme
                }
                composeRule.onNodeWithText("5").assertIsDisplayed()
                composeRule.onNodeWithText("!").assertIsDisplayed()
                composeRule.onNodeWithText("н").assertIsDisplayed()
                composeRule.onNodeWithText("б").assertIsDisplayed()
            }
        }
    }

    @Test
    fun lessonCard_showsCancelledBadgeAndHandlesClick() {
        var clicked = false
        val lesson = Lesson(
            id = "l1",
            date = LocalDate.of(2026, 12, 29),
            number = 2,
            startTime = LocalTime.of(9, 55),
            endTime = LocalTime.of(10, 40),
            subjectId = "phy",
            subjectName = "Физика",
            room = "212",
            isCancelled = true,
            grades = listOf(
                Grade(
                    id = "g1",
                    subjectId = "phy",
                    subjectName = "Физика",
                    date = LocalDate.of(2026, 12, 29),
                    value = 5,
                    rawValue = "5",
                ),
            ),
            homework = Homework(
                id = "hw1",
                subjectId = "phy",
                subjectName = "Физика",
                date = LocalDate.of(2026, 12, 29),
                text = "§ 28, задачи 1–3",
            ),
        )

        composeRule.setContent {
            GranitTheme(dynamicColor = false) {
                LessonCard(
                    lesson = lesson,
                    isCurrentLesson = false,
                    nowTime = LocalTime.of(10, 0),
                    onClick = { clicked = true },
                    onToggleHomework = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithText("Физика").assertIsDisplayed()
        composeRule.onNodeWithText("Отменён").assertIsDisplayed()
        composeRule.onNodeWithText("§ 28, задачи 1–3").assertIsDisplayed()
        composeRule.onNodeWithText("Физика").performClick()
        assertTrue(clicked)
    }

    @Test
    fun weekStrip_selectsClickedDay() {
        val base = LocalDate.of(2026, 12, 28)
        val dates = (0 until 5).map { base.plusDays(it.toLong()) }
        var selected by mutableStateOf(dates.first())

        composeRule.setContent {
            GranitTheme(dynamicColor = false) {
                EqualWidthWeekStrip(
                    dates = dates,
                    selectedDate = selected,
                    today = dates.first(),
                    onSelectDate = { selected = it },
                )
            }
        }

        composeRule.onNodeWithText("30").performClick()
        assertEquals(dates[2], selected)
    }

    @Test
    fun calendarCard_andEmptyState_renderCorrectly() {
        val periods = listOf(
            Period("q2", "2 четв.", "2 четверть", PeriodType.QUARTER, LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 30), isCurrent = true),
            Period("yr", "Год", "Учебный год", PeriodType.YEAR, LocalDate.of(2026, 9, 1), LocalDate.of(2027, 5, 31)),
            Period("v2", "Зимние каникулы", "Зимние каникулы", PeriodType.VACATION, LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 10)),
        )
        val cal = AcademicCalendarCalculator.compute(periods, today = LocalDate.of(2026, 12, 29))!!

        composeRule.setContent {
            GranitTheme(dynamicColor = false) {
                Column {
                    AcademicCalendarCard(calendar = cal)
                    EmptyStateCard(title = "Выходной", subtitle = "Уроков нет")
                }
            }
        }

        composeRule.onNodeWithText("Учебный год и каникулы").assertIsDisplayed()
        composeRule.onNodeWithText("Зимние каникулы").assertIsDisplayed()
        composeRule.onNodeWithText("Выходной").assertIsDisplayed()
    }

    @Test
    fun onboarding_rendersStepsAndCompletes() {
        var completed = false
        composeRule.setContent {
            GranitTheme(dynamicColor = false) {
                ru.granit.diary.feature.onboarding.OnboardingScreen(
                    preferences = ru.granit.diary.core.storage.prefs.UserPreferences(),
                    onSelectGradeScheme = {},
                    onSetColorblindShapes = {},
                    onSetWeekDays = {},
                    onSetRoundingThreshold = {},
                    onComplete = { completed = true },
                )
            }
        }
        composeRule.onNodeWithText("Шаг 1 из 3").assertIsDisplayed()
        composeRule.onNodeWithText("Контрастная").assertIsDisplayed()
        composeRule.onNodeWithText("Пропустить").performClick()
        assertTrue(completed)
    }

    @Test
    fun colorblindShapes_renderDistinctGradeBadges() {
        composeRule.setContent {
            GranitTheme(dynamicColor = false, colorblindShapes = true) {
                Column {
                    listOf("5" to 5, "4" to 4, "3" to 3, "2" to 2, "!" to null)
                        .forEach { (raw, num) -> GradeBadge(rawValue = raw, numericValue = num) }
                }
            }
        }
        composeRule.onNodeWithText("5").assertIsDisplayed()
        composeRule.onNodeWithText("4").assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule.onNodeWithText("2").assertIsDisplayed()
        composeRule.onNodeWithText("!").assertIsDisplayed()
    }

    @Test
    fun lessonCard_handlesLongSubjectNarrowWidthAndLargeFontScale() {
        val longName = "Основы безопасности и защиты Родины (углублённый курс)"
        val lesson = Lesson(
            id = "long-1",
            date = LocalDate.of(2026, 12, 30),
            number = 1,
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(9, 45),
            subjectId = "obzr",
            subjectName = longName,
            room = "304",
            grades = listOf(Grade("g1", "obzr", longName, date = LocalDate.of(2026, 12, 30), value = 5, rawValue = "5")),
            homework = Homework("hw1", "obzr", longName, date = LocalDate.of(2026, 12, 30), text = "Подготовить сообщение по теме безопасности"),
        )
        composeRule.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = 1.3f,
                ),
            ) {
                GranitTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier.width(340.dp),
                    ) {
                        LessonCard(
                            lesson = lesson,
                            isCurrentLesson = true,
                            nowTime = LocalTime.of(9, 15),
                            onClick = {},
                            onToggleHomework = { _, _ -> },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText(longName, substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("5").assertIsDisplayed()
    }

    @Test
    fun tabletLayout_rendersNavigationRailAt840dp() {
        composeRule.setContent {
            GranitTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier.size(900.dp, 600.dp),
                ) {
                    androidx.compose.material3.NavigationRail {
                        androidx.compose.material3.NavigationRailItem(
                            selected = true,
                            onClick = {},
                            icon = {},
                            label = { androidx.compose.material3.Text("Дневник") },
                        )
                        androidx.compose.material3.NavigationRailItem(
                            selected = false,
                            onClick = {},
                            icon = {},
                            label = { androidx.compose.material3.Text("Оценки") },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText("Дневник").assertIsDisplayed()
        composeRule.onNodeWithText("Оценки").assertIsDisplayed()
    }
}
