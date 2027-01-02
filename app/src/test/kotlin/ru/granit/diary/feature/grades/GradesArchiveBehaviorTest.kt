package ru.granit.diary.feature.grades

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.calculator.ArchiveGradesCalculator
import ru.granit.diary.core.model.entity.FinalGrade

class GradesArchiveBehaviorTest {

    @Test
    fun `deduplicates grades for one subject and matches missing ids by normalized name`() {
        val finals = listOf(
            FinalGrade("alg", "Алгебра", "arch_2025_year", 4, "4", LocalDate.of(2026, 5, 25), "3011", "Годовая"),
            FinalGrade("alg", "алгебра", "arch_2025_year", 5, "5", LocalDate.of(2026, 6, 10), "3012", "Экзамен"),
            FinalGrade("", "АЛГЕБРА ", "arch_2025_year", 5, "5", LocalDate.of(2026, 6, 15), "3013", "Итоговая"),
            FinalGrade("", "Алгебра", "arch_2025_year", 4, "4", null, "3011", "Годовая"),
        )
        val rows = ArchiveGradesCalculator.buildArchiveRows(finals)
        assertEquals(1, rows.size)
        assertEquals(listOf("3011", "3012", "3013"), rows.first().finals.map { it.estimateTypeCode })
        assertEquals(finals.first(), rows.first().finals.first())
    }

    @Test
    fun `search filters archive rows case-insensitively`() {
        val finals = listOf(
            FinalGrade("alg", "Алгебра", "arch_2025_year", 5, "5", estimateTypeCode = "3011"),
            FinalGrade("lit", "Литература", "arch_2025_year", 4, "4", estimateTypeCode = "3011"),
            FinalGrade("phy", "Физика", "arch_2025_year", 5, "5", estimateTypeCode = "3011"),
        )
        val found = ArchiveGradesCalculator.buildArchiveRows(finals, query = "ЛИТ")
        assertEquals(1, found.size)
        assertEquals("Литература", found.first().subjectName)
        assertTrue(ArchiveGradesCalculator.buildArchiveRows(finals, query = "химия").isEmpty())
    }

    @Test
    fun `switching archive year resolves matching year finals only`() {
        val all = listOf(
            FinalGrade("alg", "Алгебра", "arch_2024_year", 4, "4", LocalDate.of(2025, 5, 29), "3011"),
            FinalGrade("alg", "Алгебра", "arch_2025_year", 5, "5", LocalDate.of(2026, 5, 29), "3011"),
        )
        val y2024 = ArchiveGradesCalculator.finalsForYear(all, 2024)
        val y2025 = ArchiveGradesCalculator.finalsForYear(all, 2025)
        assertEquals(1, y2024.size)
        assertEquals(4, y2024.first().value)
        assertEquals(1, y2025.size)
        assertEquals(5, y2025.first().value)
    }

    @Test
    fun `buildAllYearsMatrix keeps distinct keys when subjects share the same name`() {
        val finals = listOf(
            FinalGrade("subj-1", "Алгебра", "arch_2025_year", 5, "5", LocalDate.of(2026, 5, 29), "3011"),
            FinalGrade("subj-2", "Алгебра", "arch_2025_year", 4, "4", LocalDate.of(2026, 5, 29), "3011"),
        )
        val matrix = buildAllYearsMatrix(finals)
        assertEquals(2, matrix.size)
        assertEquals(2, matrix.map { it.key }.toSet().size)
    }
}
