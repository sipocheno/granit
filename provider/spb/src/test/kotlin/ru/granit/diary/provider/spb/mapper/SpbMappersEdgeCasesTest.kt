package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.entity.Lesson

class SpbMappersEdgeCasesTest {

    @Test
    fun totalPagesDefaultsToOneOnCorruptedJsonOrHtml() {
        assertEquals(1, SpbMappers.extractTotalPages("<html>Техработы</html>"))
        assertEquals(1, SpbMappers.extractTotalPages("{not valid json"))
        assertEquals(3, SpbMappers.extractTotalPages("""{"data":{"total_pages":"3"}}"""))
    }

    @Test
    fun dateParserHandlesKnownFormatsAndRejectsGarbage() {
        val d = SpbDateParser.parseDate("14.09.2026")
        assertEquals(2026, d?.year)
        assertEquals(9, d?.monthValue)
        assertEquals(14, d?.dayOfMonth)
        assertNull(SpbDateParser.parseDate("не-дата"))
    }

    @Test
    fun unknownEnvelopeAndMalformedItemsAreNotEmptySnapshots() {
        assertTrue(runCatching { SpbMappers.parseHomeworkJson("""{"data":{"other":[]}}""") }.isFailure)
        assertTrue(runCatching { SpbMappers.parseScheduleJson("""{"data":{"items":[null]}}""") }.isFailure)
    }

    @Test
    fun periodsParserHandlesEmptyItemsSafely() {
        val periods = SpbMappers.parsePeriodsJson("""{"data":{"items":[]}}""")
        assertTrue(periods.isEmpty())
    }

    @Test
    fun mergePrefersActiveDuplicateAndNumbersMultiDayLessonsPerDay() {
        val date1 = LocalDate.of(2026, 12, 21)
        val cancelled = Lesson(
            id = "c1",
            date = date1,
            number = 2,
            startTime = null,
            endTime = null,
            subjectId = "phy",
            subjectName = "Физика",
            isCancelled = true,
        )
        val active = cancelled.copy(id = "a1", isCancelled = false)
        val merged = SpbScheduleMapper.mergeScheduleAndLessons(emptyList(), listOf(cancelled, active))
        assertEquals(1, merged.size)
        assertFalse(merged.single().isCancelled)

        val raw = """
            {
              "data": {
                "items": [
                  { "id": 1, "date": "21.12.2026", "datetime_from": "21.12.2026 09:00:00", "subject_name": "Алгебра" },
                  { "id": 2, "date": "22.12.2026", "datetime_from": "22.12.2026 10:50:00", "subject_name": "История" },
                  { "id": 3, "date": "22.12.2026", "datetime_from": "22.12.2026 09:00:00", "subject_name": "Физика" },
                  { "id": 4, "date": "23.12.2026", "subject_name": "Химия" },
                  { "id": 5, "date": "23.12.2026", "subject_name": "Биология" }
                ]
              }
            }
        """.trimIndent()
        val parsed = SpbScheduleMapper.parseScheduleJson(raw)
        assertEquals(listOf(1, 1, 2, 1, 2), parsed.map { it.number })
        assertEquals(listOf("Алгебра", "Физика", "История", "Химия", "Биология"), parsed.map { it.subjectName })
    }

    @Test
    fun homeworkEncodesUuidAndAlignsTaskIdsAndParsesOffsetTimeInMoscow() {
        val raw = """
            {
              "data": {
                "items": [
                  {
                    "id": 10,
                    "date": "14.12.2026",
                    "subject_name": "Физика",
                    "tasks": [
                      { "id": 101, "task_name": "§ 1", "files": [{ "uuid": "a/b+c=d", "name": "f.pdf" }] },
                      { "id": 102, "task_name": "№ 2" }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val fromList = SpbHomeworkMapper.parseHomeworkJson(raw, studentId = "1")
        val fromLesson = SpbMappers.parseScheduleJson(raw, studentId = "1").single().homework
        assertEquals(2, fromList.size)
        assertEquals(fromList.first().id, fromLesson?.id)
        assertEquals("§ 1\n№ 2", fromLesson?.text)
        assertTrue(fromLesson?.attachments?.single()?.url?.endsWith("p_uuid=a%2Fb%2Bc%3Dd") == true)
        assertEquals(LocalTime.of(9, 0), SpbDateParser.parseTime("2026-12-14T06:00:00Z"))
        assertEquals(LocalTime.of(9, 0), SpbDateParser.parseTime("2026-12-14T06:00:00+00:00"))
    }
}
