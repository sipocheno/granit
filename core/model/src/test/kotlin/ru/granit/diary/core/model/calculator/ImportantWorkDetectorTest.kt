package ru.granit.diary.core.model.calculator

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class ImportantWorkDetectorTest {
    @Test
    fun detectsRussianAssessmentKeywords() {
        assertEquals("Контрольная", ImportantWorkDetector.detectLabel("Контрольная работа №3"))
        assertEquals("Диктант", ImportantWorkDetector.detectLabel("Словарный диктант"))
        assertEquals("Лабораторная", ImportantWorkDetector.detectLabel("Лабораторная работа по оптике"))
        assertEquals("ВПР", ImportantWorkDetector.detectLabel("Подготовка к ВПР"))
        assertEquals("Зачёт", ImportantWorkDetector.detectLabel("Зачет по геометрии"))
        assertEquals("Тест", ImportantWorkDetector.detectLabel("Тест"))
        assertEquals("Тест", ImportantWorkDetector.detectLabel("Тестирование"))
        assertEquals("Тест", ImportantWorkDetector.detectLabel("Мини-тест"))
        assertNull(ImportantWorkDetector.detectLabel("Промежуточная аттестация"))
        assertNull(ImportantWorkDetector.detectLabel("Аттестационная работа"))
        assertNull(ImportantWorkDetector.detectLabel("Повторение изученного материала"))
        assertNull(ImportantWorkDetector.detectLabel(null, ""))
    }
}
