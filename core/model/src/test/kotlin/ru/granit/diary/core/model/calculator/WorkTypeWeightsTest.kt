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
    fun `formatWeight formats integers and halves in Russian locale`() {
        assertEquals("×1", WorkTypeWeights.formatWeight(1.0))
        assertEquals("×2", WorkTypeWeights.formatWeight(2.0))
        assertEquals("×1,5", WorkTypeWeights.formatWeight(1.5))
    }
}
