package ru.granit.diary.provider.spb.mock

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class FakeSpbRemoteSourceTest {

    @Test
    fun `provides realistic russian demo data across modules`() = runTest {
        val monday = LocalDate.of(2026, 12, 14)
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)
        val source = FakeSpbRemoteSource(anchorDate = monday, simulatedDelayMillis = 0L)

        val students = source.fetchStudents().getOrNull().orEmpty()
        assertTrue(students.size >= 2)

        val periods = source.fetchPeriods(students.first().id).getOrNull().orEmpty()
        assertTrue(periods.any { it.isCurrent })

        val lessons = source.fetchSchedule(students.first().id, monday, monday.plusDays(6)).getOrNull().orEmpty()
        assertTrue(lessons.isNotEmpty())
        // Воскресенье — выходной
        assertTrue(lessons.none { it.date.dayOfWeek == DayOfWeek.SUNDAY })

        val grades = source.fetchGrades(students.first().id, "q2", monday.minusDays(30), monday).getOrNull().orEmpty()
        assertTrue(grades.any { it.isNumeric })
        assertTrue(grades.any { it.isAttendanceMark })

        val homework = source.fetchHomework(students.first().id, monday, monday.plusDays(5)).getOrNull().orEmpty()
        assertTrue(homework.any { it.attachments.isNotEmpty() })

        val yearly = source.fetchYearlyFinalGrades(students.first().id).getOrNull().orEmpty()
        assertEquals(setOf("arch_2025_year", "arch_2024_year"), yearly.map { it.periodId }.toSet())
    }
}
