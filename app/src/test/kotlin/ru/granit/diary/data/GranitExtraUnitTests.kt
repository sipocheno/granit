package ru.granit.diary.data

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.calculator.ImportantWorkDetector
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.BellSlot

class GranitExtraUnitTests {

    @Test
    fun configQrEncodeDecodeRoundTrip() {
        val cfg = SharedSchoolConfig(
            roundingThreshold = 4.65,
            workTypeWeights = mapOf("Контрольная работа" to 2.0, "Ответ на уроке" to 1.0),
            customBellsEnabled = true,
            customBells = listOf(BellSlot(1, 9 * 60, 9 * 60 + 45)),
            customBellDurationMinutes = 40,
            customBreakDurationMinutes = 10,
            saturdayProfileId = "short",
        )
        val encoded = ConfigQrHelper.encodePayload(cfg)
        assertTrue(encoded.startsWith("GRANITCFG1:"))
        val decoded = ConfigQrHelper.decodePayload(encoded).getOrThrow()
        assertEquals(cfg.roundingThreshold, decoded.roundingThreshold)
        assertEquals(cfg.workTypeWeights, decoded.workTypeWeights)
        assertEquals(cfg.customBellsEnabled, decoded.customBellsEnabled)
        assertEquals(cfg.customBells, decoded.customBells)
        assertEquals(cfg.saturdayProfileId, decoded.saturdayProfileId)
    }

    @Test
    fun configQrRejectsCorruptOrOversizedPayload() {
        assertTrue(ConfigQrHelper.decodePayload("GRANITCFG1:%%%not-base64%%%").isFailure)
        val oversized = "A".repeat(70 * 1024)
        assertTrue(ConfigQrHelper.decodePayload(oversized).isFailure)
    }

    @Test
    fun importantWorkDetectorMatchesRussianStems() {
        val lesson = Lesson(
            id = "l1",
            date = LocalDate.of(2026, 12, 30),
            number = 2,
            startTime = LocalTime.of(9, 55),
            endTime = LocalTime.of(10, 40),
            subjectId = "math",
            subjectName = "Алгебра",
            topic = "Подготовка к контрольной работе",
            homework = Homework("h1", "math", "Алгебра", null, LocalDate.of(2026, 12, 30), "Повторить формулы"),
            grades = emptyList(),
        )
        assertEquals("Контрольная", ImportantWorkDetector.detectForLesson(lesson))
        assertEquals("Зачёт", ImportantWorkDetector.detectLabel("итоговый зачет по разделу"))
        assertNull(ImportantWorkDetector.detectLabel("обычный урок повторения"))
    }

    @Test
    fun workTypeWeightsPrioritizesOverrideThenTypeThenPortal() {
        val weights = mapOf("Тест" to 1.5)
        assertEquals(3.0, WorkTypeWeights.resolveWeight("Тест", 1.0, weights, gradeOverrideWeight = 3.0))
        assertEquals(1.5, WorkTypeWeights.resolveWeight("Тест", 1.0, weights, gradeOverrideWeight = null))
        assertEquals(2.0, WorkTypeWeights.resolveWeight("Доклад", 2.0, weights, gradeOverrideWeight = null))
        val grade = Grade("g1", "s1", "Физика", null, LocalDate.of(2026, 12, 30), 5, "5", weight = 1.0, workType = "Тест")
        assertNotNull(grade.value)
    }
}
