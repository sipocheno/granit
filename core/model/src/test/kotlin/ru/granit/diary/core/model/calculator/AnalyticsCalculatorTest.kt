package ru.granit.diary.core.model.calculator

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson

class AnalyticsCalculatorTest {

    @Test
    fun `empty data returns null percentages and zero counters`() {
        val report = AnalyticsCalculator.compute(
            grades = emptyList(),
            finalGrades = emptyList(),
            lessons = emptyList(),
            homeworks = emptyList(),
            teachersCount = 0,
        )

        assertNull(report.overallAverage)
        assertNull(report.weightedQualityPercent)
        assertNull(report.successPercent)
        assertNull(report.attendancePercent)
        assertNull(report.homeworkCompletionPercent)
        assertEquals(0, report.totalNumericGrades)
        assertEquals(0, report.currentGoodStreak)
        assertEquals(0, report.bestGoodStreak)
    }

    @Test
    fun `computes streaks, attendance, quality, finals and previous delta`() {
        val mon = LocalDate.of(2026, 9, 7)
        val tue = mon.plusDays(1)
        val grades = listOf(
            Grade("1", "s1", "Алгебра", null, mon, 5, "5", workType = "Контрольная"),
            Grade("2", "s1", "Алгебра", null, mon, 4, "4", workType = "Ответ на уроке"),
            Grade("3", "s2", "Физика", null, tue, 3, "3", workType = "Ответ на уроке"),
            Grade("4", "s1", "Алгебра", null, tue, 5, "5", workType = "Контрольная"),
            Grade("5", "s1", "Алгебра", null, tue, 5, "5", workType = "Контрольная"),
            Grade("6", "s2", "Физика", null, tue, 5, "5", workType = "Ответ на уроке"),
            Grade("7", "s2", "Физика", null, tue, null, "н", workType = "Посещаемость", isAttendanceMark = true),
            Grade("8", "s2", "Физика", null, tue, null, "!", workType = "Замечание", isAttendanceMark = true),
        )
        val prevGrades = listOf(
            Grade("p1", "s1", "Алгебра", null, mon.minusMonths(1), 4, "4"),
        )
        val lessons = listOf(
            Lesson("l1", mon, 1, LocalTime.of(9, 0), LocalTime.of(9, 45), "s1", "Алгебра"),
            Lesson("l2", mon, 2, LocalTime.of(10, 0), LocalTime.of(10, 45), "s2", "Физика"),
            Lesson("l3", tue, 1, LocalTime.of(9, 0), LocalTime.of(9, 45), "s1", "Алгебра"),
            Lesson("l4", tue, 2, LocalTime.of(10, 0), LocalTime.of(10, 45), "s2", "Физика"),
        )
        val homeworks = listOf(
            Homework("h1", "s1", "Алгебра", null, mon, "№1", isCompleted = true),
            Homework("h2", "s2", "Физика", null, tue, "№2", isCompleted = false, isPersonal = true),
        )
        val finals = listOf(
            FinalGrade("s1", "Алгебра", "p1", 5, "5"),
            FinalGrade("s2", "Физика", "p1", 4, "4"),
        )

        val report = AnalyticsCalculator.compute(
            grades = grades,
            finalGrades = finals,
            lessons = lessons,
            homeworks = homeworks,
            teachersCount = 13,
            previousPeriodLabel = "I полуг.",
            previousPeriodGrades = prevGrades,
        )

        assertEquals(6, report.totalNumericGrades)
        assertEquals(4.5, report.overallAverage!!, 1e-6)
        assertEquals(1, report.absencesCount)
        assertEquals(1, report.remarksCount)
        assertEquals(75.0, report.attendancePercent!!, 1e-6)
        assertEquals(5.0 / 6.0 * 100.0, report.weightedQualityPercent!!, 1e-6)
        assertEquals(100.0, report.successPercent!!, 1e-6)
        assertEquals(3, report.currentGoodStreak)
        assertEquals(3, report.bestGoodStreak)
        assertEquals(50.0, report.homeworkCompletionPercent!!, 1e-6)
        assertEquals(1, report.personalHomeworkCount)
        assertEquals(13, report.totalTeachers)
        assertEquals(0.5, report.averageDeltaVsPrevious!!, 1e-6)
        assertNotNull(report.finalSummary)
        assertEquals(2, report.finalSummary.matchingProjected)
        assertEquals(DayOfWeek.MONDAY, report.weekdays.first().dayOfWeek)
    }

    @Test
    fun `same day absence and grade are excluded regardless of ID order`() {
        val date = LocalDate.of(2026, 9, 1)
        val absence = Grade("a", "s1", "Алгебра", null, date, null, "н")
        val grade = Grade("z", "s1", "Алгебра", null, date, 2, "2")
        val otherDays = listOf(
            grade.copy(date = date.minusDays(2), value = 5, rawValue = "5"),
            grade.copy(date = date.minusDays(1), value = 5, rawValue = "5"),
            grade.copy(date = date.plusDays(1), value = 4, rawValue = "4"),
            absence.copy(date = date.plusDays(2)),
            grade.copy(date = date.plusDays(3), value = 4, rawValue = "4"),
        )
        val result = assertNotNull(AnalyticsDetailsCalculator.computeAttendanceCorrelation(otherDays + absence + grade))
        assertEquals(2, result.countAfterAbsence)
        assertEquals(4.0, result.avgAfterAbsence)
        assertEquals(2, result.countWithoutAbsence)
        assertEquals(5.0, result.avgWithoutAbsence)
        val reversed = otherDays + absence.copy(id = "z") + grade.copy(id = "a")
        assertEquals(result, AnalyticsDetailsCalculator.computeAttendanceCorrelation(reversed))
    }

    @Test
    fun `attendance excludes absences in a missing week`() {
        val first = LocalDate.of(2026, 9, 7)
        val lesson = Lesson("l1", first, 1, null, null, "s1", "Алгебра")
        val absence = Grade("g1", "s1", "Алгебра", null, first, null, "н")
        val report = AnalyticsCalculator.compute(
            grades = listOf(absence, absence.copy(id = "g2", date = first.plusWeeks(1))),
            finalGrades = emptyList(),
            lessons = listOf(lesson, lesson.copy(id = "l2", date = first.plusWeeks(2))),
            homeworks = emptyList(),
            teachersCount = 0,
        )

        assertEquals(50.0, report.attendancePercent)
        assertEquals(2, report.absencesCount)
    }

    @Test
    fun `picks highest-priority final grade once per subject`() {
        val date = LocalDate.of(2026, 5, 28)
        val grades = listOf(
            Grade("g1", "s1", "Алгебра", null, date, 4, "4"),
        )
        val finals = listOf(
            FinalGrade("s1", "Алгебра", "arch_2025_year", 3, "3", estimateTypeCode = "3011"),
            FinalGrade("s1", "Алгебра", "arch_2025_year", 4, "4", estimateTypeCode = "3012"),
            FinalGrade("s1", "Алгебра", "arch_2025_year", 5, "5", estimateTypeCode = "3013"),
        )
        val report = AnalyticsCalculator.compute(
            grades = grades,
            finalGrades = finals,
            lessons = emptyList(),
            homeworks = emptyList(),
            teachersCount = 0,
        )
        assertEquals(5, report.bestSubjects.single().officialFinal)
        val summary = assertNotNull(report.finalSummary)
        assertEquals(1, summary.distribution.total)
        assertEquals(1, summary.distribution.count5)
        assertEquals(1, summary.higherThanProjected)
    }
}
