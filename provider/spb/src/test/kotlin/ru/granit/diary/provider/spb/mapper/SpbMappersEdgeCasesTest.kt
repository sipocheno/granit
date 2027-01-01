package ru.granit.diary.provider.spb.mapper

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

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
}
