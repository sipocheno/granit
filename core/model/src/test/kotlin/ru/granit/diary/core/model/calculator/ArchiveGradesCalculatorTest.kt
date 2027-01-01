package ru.granit.diary.core.model.calculator

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.BellProfile
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType

class ArchiveGradesCalculatorTest {

    @Test
    fun `academicYearStartOf splits correctly on September 1`() {
        assertEquals(2025, ArchiveGradesCalculator.academicYearStartOf(LocalDate.of(2025, 9, 1)))
        assertEquals(2025, ArchiveGradesCalculator.academicYearStartOf(LocalDate.of(2026, 5, 31)))
        assertEquals(2025, ArchiveGradesCalculator.academicYearStartOf(LocalDate.of(2026, 8, 31)))
    }

    @Test
    fun `parseArchiveYearFromPeriodId parses valid arch ids`() {
        assertEquals(2023, ArchiveGradesCalculator.parseArchiveYearFromPeriodId("arch_2023_year"))
        assertEquals(2021, ArchiveGradesCalculator.parseArchiveYearFromPeriodId("arch_2021_q2"))
        assertNull(ArchiveGradesCalculator.parseArchiveYearFromPeriodId("period_123"))
    }

    @Test
    fun `buildArchiveRows merges subjects case-insensitively and orders year-exam-final`() {
        val finals = listOf(
            FinalGrade(subjectId = "s1", subjectName = "Алгебра", periodId = "arch_2024_year", value = 5, rawValue = "5", date = LocalDate.of(2025, 5, 29), estimateTypeCode = "3013", estimateTypeName = "Итоговая"),
            FinalGrade(subjectId = "", subjectName = "алгебра ", periodId = "arch_2024_year", value = 4, rawValue = "4", date = LocalDate.of(2025, 5, 20), estimateTypeCode = "3011", estimateTypeName = "Годовая"),
            FinalGrade(subjectId = "s1", subjectName = "Алгебра", periodId = "arch_2024_year", value = 5, rawValue = "5", date = LocalDate.of(2025, 5, 25), estimateTypeCode = "3012", estimateTypeName = "Экзамен"),
            FinalGrade(subjectId = "", subjectName = "АЛГЕБРА", periodId = "arch_2024_year", value = 4, rawValue = "4", date = null, estimateTypeCode = "3011", estimateTypeName = "Годовая"),
            FinalGrade(subjectId = "s2", subjectName = "Физика", periodId = "arch_2024_year", value = 5, rawValue = "5", date = LocalDate.of(2025, 5, 29), estimateTypeCode = "3011", estimateTypeName = "Годовая"),
        )
        val rows = ArchiveGradesCalculator.buildArchiveRows(finals)
        assertEquals(2, rows.size)
        assertEquals(listOf("3011", "3012", "3013"), rows[0].finals.map { it.estimateTypeCode })
        assertEquals(1, ArchiveGradesCalculator.buildArchiveRows(finals, query = "физ").size)
    }

    @Test
    fun `archive follows a renamed subject by id and separates identical names`() {
        val original = FinalGrade("s1", "Математика", "arch_2024_year", 5, "5", estimateTypeCode = "3011")
        val renamed = original.copy(subjectName = "Алгебра", estimateTypeCode = "3012")
        val other = renamed.copy(subjectId = "s2", subjectName = "АЛГЕБРА")

        val rows = ArchiveGradesCalculator.buildArchiveRows(listOf(original, renamed, other))

        assertEquals(2, rows.size)
        assertEquals(listOf(original, renamed), rows.single { it.subjectId == "s1" }.finals)
    }

    @Test
    fun `availableArchiveYears excludes current year and sorts descending`() {
        val periods = listOf(
            Period("p1", "1 четв.", "1 четв.", PeriodType.QUARTER, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 10, 31), isCurrent = true),
            Period("p0", "Год", "Год", PeriodType.YEAR, LocalDate.of(2023, 9, 1), LocalDate.of(2024, 5, 31)),
        )
        val finals = listOf(
            FinalGrade(subjectId = "s1", subjectName = "Русский", periodId = "arch_2024_year", value = 4, rawValue = "4"),
            FinalGrade(subjectId = "s1", subjectName = "Русский", periodId = "other", value = 5, rawValue = "5", date = LocalDate.of(2022, 5, 30)),
        )
        assertEquals(listOf(2024, 2023, 2021), ArchiveGradesCalculator.availableArchiveYears(periods, finals, currentYearStart = 2026))
    }

    @Test
    fun `grade 1 is handled in summary, distribution, border and russian plural`() {
        val grades = listOf(
            Grade(id = "g1", subjectId = "s1", subjectName = "Математика", date = LocalDate.of(2026, 10, 1), value = 1, rawValue = "1"),
            Grade(id = "g2", subjectId = "s1", subjectName = "Математика", date = LocalDate.of(2026, 10, 2), value = 2, rawValue = "2"),
        )
        val summary = GradeCalculator.summarize(grades, roundingThreshold = 4.50)
        assertEquals(1.5, summary.average)
        assertEquals(2, summary.projectedFinal)
        assertEquals(1, summary.distribution.count1)
        assertEquals(1, summary.distribution.count2)
        assertEquals("0 единиц", RussianPlural.ones(0))
        assertEquals("1 единица", RussianPlural.ones(1))
        assertEquals("2 единицы", RussianPlural.ones(2))
        assertEquals("5 единиц", RussianPlural.ones(5))
        assertEquals("11 единиц", RussianPlural.ones(11))
    }

    @Test
    fun `bell profile displayName normalizes legacy saturday label and formats summary`() {
        val legacy = BellProfile(BellProfile.ID_SATURDAY, "Суббота", BellPresets.STANDARD.take(6))
        assertEquals("Укороченные (40 мин)", legacy.displayName())
        assertTrue(legacy.shortScheduleSummary().contains("6 ур."))
        val custom = BellProfile("custom", "Моя смена", BellPresets.STANDARD.take(4))
        assertEquals("Моя смена", custom.displayName())
    }
}
