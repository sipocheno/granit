package ru.granit.diary.core.model.calculator

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorkTypeWeightsTest {

    @Test
    fun `resolveWeight prioritizes override then workType then portalWeight`() {
        val weights = mapOf(WorkTypeWeights.normalize("Контрольная работа") to 2.0)

        assertEquals(
            3.0,
            WorkTypeWeights.resolveWeight("Контрольная работа", 1.0, weights, gradeOverrideWeight = 3.0),
        )
        assertEquals(
            2.0,
            WorkTypeWeights.resolveWeight("  контрольная   работа ", 1.0, weights, gradeOverrideWeight = null),
        )
        assertEquals(
            1.5,
            WorkTypeWeights.resolveWeight("Диктант", 1.5, weights, gradeOverrideWeight = null),
        )
        assertEquals(
            1.0,
            WorkTypeWeights.resolveWeight(null, 0.0, weights, gradeOverrideWeight = null),
        )
    }

    @Test
    fun `mergeWorkTypeNames deduplicates case-insensitively and preserves discovered`() {
        val merged = WorkTypeWeights.mergeWorkTypeNames(
            listOf("Олимпиада", "контрольная работа", "  ", "Контрольная работа"),
        )
        assertTrue(merged.any { it == "Олимпиада" })
        assertEquals(1, merged.count { WorkTypeWeights.normalize(it) == WorkTypeWeights.normalize("Контрольная работа") })
    }

    @Test
    fun `formatWeight formats integers and decimals in Russian locale`() {
        assertEquals("×1", WorkTypeWeights.formatWeight(1.0))
        assertEquals("×2", WorkTypeWeights.formatWeight(2.0))
        assertEquals("×1,3", WorkTypeWeights.formatWeight(1.3))
        assertEquals("×1,5", WorkTypeWeights.formatWeight(1.5))
        assertTrue(1.3 in WorkTypeWeights.PRESET_WEIGHTS)
    }

    @Test
    fun `defaultWeightFor matches tiers with yo normalization and longest-first priority`() {
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("Административная контрольная работа"))
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("Административная контрольная"))
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("Контрольная практическая работа"))
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("Контрольный диктант"))
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("  контрольная   работа "))
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("Классное сочинение"))
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("Дифференцированный зачёт"))
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("Зачёт"))
        assertEquals(1.5, WorkTypeWeights.defaultWeightFor("Зачет"))

        assertEquals(1.4, WorkTypeWeights.defaultWeightFor("Словарный диктант"))
        assertEquals(1.4, WorkTypeWeights.defaultWeightFor("Домашнее сочинение"))
        assertEquals(1.4, WorkTypeWeights.defaultWeightFor("Аудирование"))
        assertEquals(1.4, WorkTypeWeights.defaultWeightFor("Изложение"))

        assertEquals(1.3, WorkTypeWeights.defaultWeightFor("Проверочная работа"))
        assertEquals(1.3, WorkTypeWeights.defaultWeightFor("Практическая работа"))
        assertEquals(1.3, WorkTypeWeights.defaultWeightFor("Лабораторная работа"))
        assertEquals(1.3, WorkTypeWeights.defaultWeightFor("Срезовая работа"))

        assertEquals(1.2, WorkTypeWeights.defaultWeightFor("Самостоятельная работа"))

        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Работа на уроке"))
        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Домашнее задание"))
        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Ведение тетради"))
        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Тест"))
        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Чтение наизусть"))
        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Работа над ошибками"))
        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Викторина"))
        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Дистанционный урок"))
        assertEquals(1.0, WorkTypeWeights.defaultWeightFor("Неизвестный тип"))
    }

    @Test
    fun `resolveWeight honors useDefaultTypeWeights flag and overrides`() {
        assertEquals(1.5, WorkTypeWeights.resolveWeight("Контрольная работа", 1.0, emptyMap(), null, true))
        assertEquals(1.0, WorkTypeWeights.resolveWeight("Контрольная работа", 2.0, emptyMap(), null, false))
        assertEquals(
            1.3,
            WorkTypeWeights.resolveWeight(
                "Самостоятельная работа",
                1.0,
                mapOf(WorkTypeWeights.normalize("Самостоятельная работа") to 1.3),
                null,
                false,
            ),
        )
        assertEquals(2.0, WorkTypeWeights.resolveWeight("Тест", 1.0, emptyMap(), 2.0, false))
        assertEquals(2.0, WorkTypeWeights.resolveWeight("Промежуточная аттестация", 2.0, emptyMap(), null, true))
        assertEquals(1.0, WorkTypeWeights.resolveWeight("Мини-тест", 2.0, emptyMap(), null, true))
        assertEquals(1.0, WorkTypeWeights.resolveWeight("Тестирование", 2.0, emptyMap(), null, true))
    }
}
