package ru.granit.diary.data

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity

class ConfigExchangeAndNotesTest {

    @Test
    fun parseConfigHandlesValidAndInvalidJson() {
        val raw = """
            {
              "version": 1,
              "roundingThreshold": 4.65,
              "workTypeWeights": { "контрольная работа": 2.0 },
              "customBellsEnabled": true,
              "customBellDurationMinutes": 40,
              "customBreakDurationMinutes": 15
            }
        """.trimIndent()
        val parsed = ConfigExchangeHelper.parseConfig(raw).getOrThrow()
        assertEquals(4.65, parsed.roundingThreshold)
        assertEquals(2.0, parsed.workTypeWeights["контрольная работа"])
        assertEquals(true, parsed.customBellsEnabled)
        assertEquals(40, parsed.customBellDurationMinutes)
        assertEquals(15, parsed.customBreakDurationMinutes)

        assertTrue(ConfigExchangeHelper.parseConfig("{broken json").isFailure)
        assertTrue(ConfigExchangeHelper.parseConfig("{}").isFailure)
        assertTrue(ConfigQrHelper.decodePayload("{}").isFailure)
        assertTrue(ConfigExchangeHelper.parseConfig(raw.replace("1,", "99,")).isFailure)
    }

    @Test
    fun markdownExporterFormatsEmptyAndPopulatedNotes() {
        val emptyMd = NotesMarkdownExporter.buildMarkdown(emptyMap())
        assertTrue("Заметок пока нет" in emptyMd)

        val notes = mapOf(
            "l1" to LessonNoteEntity(
                lessonId = "lesson-alg-1",
                text = "Повторить формулы сокращённого умножения",
                updatedAtEpochMillis = 1_700_000_000_000L,
                reminderAtEpochMillis = 1_700_000_500_000L,
            ),
        )
        val md = NotesMarkdownExporter.buildMarkdown(notes)
        assertTrue("## lesson-alg-1" in md)
        assertTrue("Повторить формулы сокращённого умножения" in md)
        assertTrue("Напоминание:" in md)
    }
}
