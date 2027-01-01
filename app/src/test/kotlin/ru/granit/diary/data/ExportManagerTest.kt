package ru.granit.diary.data

import java.time.LocalDate
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.entity.Lesson

class ExportManagerTest {

    @Test
    fun `buildIcsContent emits valid VCALENDAR and VEVENT fields`() {
        val lesson = Lesson(
            id = "lesson-42",
            date = LocalDate.of(2026, 12, 29),
            number = 2,
            startTime = LocalTime.of(9, 55),
            endTime = LocalTime.of(10, 40),
            subjectId = "phy",
            subjectName = "Физика",
            teacherName = "Морозов А. С.",
            room = "212",
            topic = "Закон сохранения импульса",
        )
        val ics = ExportManager.buildIcsContent(listOf(lesson), "Алексей")
        assertTrue("BEGIN:VCALENDAR" in ics)
        assertTrue("BEGIN:VEVENT" in ics)
        assertTrue("UID:lesson-42@granit.diary" in ics)
        assertTrue("SUMMARY:2. Физика" in ics)
        assertTrue("LOCATION:Каб. 212" in ics)
        assertTrue("END:VCALENDAR" in ics)
        val unsafe = lesson.copy(id = "x\r\nEND:VEVENT", subjectName = "Физика🚀".repeat(25), topic = "А\rБ\r\nВ")
        val folded = ExportManager.buildIcsContent(listOf(unsafe))
        assertTrue(folded.endsWith("\r\n"))
        assertTrue(folded.split("\r\n").all { it.toByteArray().size <= 75 && '\r' !in it && '\n' !in it })
        val unfolded = folded.replace("\r\n ", "")
        assertTrue("SUMMARY:2. ${unsafe.subjectName}" in unfolded)
        assertTrue("А\\nБ\\nВ" in unfolded)
        assertTrue(unfolded.lines().count { it == "END:VEVENT" } == 1)
    }

    @Test
    fun `buildIcsContent emits VALARM for important works`() {
        val controlLesson = Lesson(
            id = "lesson-99",
            date = LocalDate.of(2026, 12, 30),
            number = 1,
            startTime = LocalTime.of(8, 30),
            endTime = LocalTime.of(9, 15),
            subjectId = "alg",
            subjectName = "Алгебра",
            topic = "Контрольная работа № 3",
        )
        val ics = ExportManager.buildIcsContent(listOf(controlLesson))
        assertTrue("BEGIN:VALARM" in ics)
        assertTrue("TRIGGER:-P1D" in ics)
        assertTrue("END:VALARM" in ics)
    }
}
