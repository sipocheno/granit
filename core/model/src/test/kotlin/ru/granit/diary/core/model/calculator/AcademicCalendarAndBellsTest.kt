package ru.granit.diary.core.model.calculator

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType

class AcademicCalendarAndBellsTest {

    @Test
    fun `computes progress and countdowns including vacations`() {
        val periods = listOf(
            Period("q1", "1 четв.", "1 четверть", PeriodType.QUARTER, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 10, 25)),
            Period("q2", "2 четв.", "2 четверть", PeriodType.QUARTER, LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 30), isCurrent = true),
            Period("yr", "Год", "Учебный год", PeriodType.YEAR, LocalDate.of(2026, 9, 1), LocalDate.of(2027, 5, 31)),
            Period("v1", "Осенние каникулы", "Осенние каникулы", PeriodType.VACATION, LocalDate.of(2026, 10, 26), LocalDate.of(2026, 11, 4)),
            Period("v2", "Зимние каникулы", "Зимние каникулы", PeriodType.VACATION, LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 10)),
        )
        val snap = AcademicCalendarCalculator.compute(periods, today = LocalDate.of(2026, 12, 20))
        assertNotNull(snap)
        assertEquals(10, snap.daysUntilPeriodEnd)
        assertEquals(11, snap.daysUntilVacation)
        assertEquals("Зимние каникулы", snap.nextVacation?.title)
        assertEquals(2, snap.vacations.size)
    }

    @Test
    fun `daysUntilPeriodEnd stops before next vacation when period endDate is expanded`() {
        val periods = listOf(
            Period("q1", "1 четв.", "1 четверть", PeriodType.QUARTER, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 4), isCurrent = true),
            Period("q2", "2 четв.", "2 четверть", PeriodType.QUARTER, LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 30)),
            Period("v1", "Осенние каникулы", "Осенние каникулы", PeriodType.VACATION, LocalDate.of(2026, 10, 26), LocalDate.of(2026, 11, 4)),
        )
        val snap = AcademicCalendarCalculator.compute(periods, today = LocalDate.of(2026, 10, 19))
        assertNotNull(snap)
        assertEquals(6, snap.daysUntilPeriodEnd)
        assertEquals(7, snap.daysUntilVacation)
    }

    @Test
    fun `applies custom bell schedule when enabled`() {
        val lesson = Lesson(
            id = "l1",
            date = LocalDate.of(2026, 12, 21),
            number = 1,
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(9, 45),
            subjectId = "alg",
            subjectName = "Алгебра",
        )
        val untouched = BellPresets.applyToLessons(listOf(lesson), enabled = false, slots = BellPresets.SECOND_SHIFT)
        assertEquals(LocalTime.of(9, 0), untouched.first().startTime)

        val shifted = BellPresets.applyToLessons(listOf(lesson), enabled = true, slots = BellPresets.SECOND_SHIFT)
        assertEquals(LocalTime.of(13, 30), shifted.first().startTime)
        assertEquals(LocalTime.of(14, 15), shifted.first().endTime)
    }

    @Test
    fun `generates bells with custom durations and detects second shift or shortened day`() {
        val generated = BellPresets.generate(
            firstStartMinutes = 13 * 60,
            lessonDurationMinutes = 35,
            breakDurationMinutes = 10,
            count = 3,
        )
        assertEquals(3, generated.size)
        assertEquals(LocalTime.of(13, 0), generated[0].startTime)
        assertEquals(LocalTime.of(13, 35), generated[0].endTime)
        assertEquals(LocalTime.of(13, 45), generated[1].startTime)

        val lesson = Lesson(
            id = "l2",
            date = LocalDate.of(2026, 12, 21),
            number = 1,
            startTime = generated[0].startTime,
            endTime = generated[0].endTime,
            subjectId = "phy",
            subjectName = "Физика",
        )
        assertEquals("Вторая смена · сокращённые", BellPresets.detectScheduleHint(listOf(lesson)))
    }
}
