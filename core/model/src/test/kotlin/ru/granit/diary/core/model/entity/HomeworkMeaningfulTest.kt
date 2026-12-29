package ru.granit.diary.core.model.entity

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeworkMeaningfulTest {

    private fun hw(text: String, personal: Boolean = false) = Homework(
        id = "1",
        subjectId = "s",
        subjectName = "Алгебра",
        date = LocalDate.of(2026, 9, 10),
        text = text,
        isPersonal = personal,
    )

    @Test
    fun `empty markers are filtered out`() {
        assertFalse(hw("не задано").isMeaningful)
        assertFalse(hw("Нет.").isMeaningful)
        assertFalse(hw("—").isMeaningful)
        assertFalse(hw(" - ").isMeaningful)
        assertFalse(hw("н/з").isMeaningful)
        assertFalse(hw("без дз").isMeaningful)
        assertFalse(hw("   ").isMeaningful)
    }

    @Test
    fun `real and personal homework stay meaningful`() {
        assertTrue(hw("§14, №125-128").isMeaningful)
        assertTrue(hw("конспект").isMeaningful)
        assertTrue(hw("нет", personal = true).isMeaningful)
    }
}
