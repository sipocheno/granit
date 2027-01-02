package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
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
}
