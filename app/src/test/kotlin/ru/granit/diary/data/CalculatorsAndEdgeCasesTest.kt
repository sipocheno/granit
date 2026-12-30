package ru.granit.diary.data

import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.calculator.AcademicCalendarCalculator
import ru.granit.diary.core.model.calculator.BorderStatus
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType

class CalculatorsAndEdgeCasesTest {

    @Test
    fun gradeCalculatorComputesWeightedAverageAndBorderStatus() {
        val grades = listOf(
            Grade("1", "math", "Алгебра", null, LocalDate.of(2026, 12, 1), 4, "4", weight = 1.0),
            Grade("2", "math", "Алгебра", null, LocalDate.of(2026, 12, 2), 5, "5", weight = 1.0),
            Grade("3", "math", "Алгебра", null, LocalDate.of(2026, 12, 3), 4, "4", weight = 1.0),
            Grade("4", "math", "Алгебра", null, LocalDate.of(2026, 12, 4), 5, "5", weight = 1.0),
            Grade("5", "math", "Алгебра", null, LocalDate.of(2026, 12, 5), 4, "4", weight = 1.0),
        )
        val summary = GradeCalculator.summarize(grades, roundingThreshold = 4.50)
        assertEquals(4, summary.projectedFinal)
        assertEquals(4.4, summary.average!!, 1e-6)
        assertEquals(BorderStatus.CHANCE_UP, summary.borderStatus)
    }

    @Test
    fun gradeCalculatorIgnoresAttendanceAndRemarksInAverage() {
        val grades = listOf(
            Grade("1", "phy", "Физика", null, LocalDate.of(2026, 12, 1), 5, "5", weight = 1.0),
            Grade("2", "phy", "Физика", null, LocalDate.of(2026, 12, 2), null, "н", isAttendanceMark = true),
            Grade("3", "phy", "Физика", null, LocalDate.of(2026, 12, 3), null, "!"),
        )
        val summary = GradeCalculator.summarize(grades, roundingThreshold = 4.50)
        assertEquals(5.0, summary.average)
        assertEquals(5, summary.projectedFinal)
        assertEquals(1, summary.distribution.total)
    }

    @Test
    fun russianPluralDeclensions() {
        assertEquals("1 урок", RussianPlural.lessons(1))
        assertEquals("2 урока", RussianPlural.lessons(2))
        assertEquals("5 уроков", RussianPlural.lessons(5))
        assertEquals("11 уроков", RussianPlural.lessons(11))
        assertEquals("21 урок", RussianPlural.lessons(21))
        assertEquals("1 оценка", RussianPlural.grades(1))
        assertEquals("4 оценки", RussianPlural.grades(4))
        assertEquals("14 оценок", RussianPlural.grades(14))
        assertEquals("1 минута", RussianPlural.minutes(1))
        assertEquals("3 минуты", RussianPlural.minutes(3))
        assertEquals("5 минут", RussianPlural.minutes(5))
    }

    @Test
    fun academicCalendarComputesVacationAndProgress() {
        val periods = listOf(
            Period("q2", "2 четв.", "2 четверть", PeriodType.QUARTER, LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 30), isCurrent = true),
            Period("yr", "Год", "Учебный год", PeriodType.YEAR, LocalDate.of(2026, 9, 1), LocalDate.of(2027, 5, 31)),
            Period("v2", "Зимние каникулы", "Зимние каникулы", PeriodType.VACATION, LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 10)),
        )
        val cal = AcademicCalendarCalculator.compute(periods, today = LocalDate.of(2026, 12, 29))
        assertTrue(cal != null)
        assertEquals("Зимние каникулы", cal.nextVacation?.title)
        assertEquals(2, cal.daysUntilVacation)
        assertTrue(cal.activeVacation == null)
    }
}
