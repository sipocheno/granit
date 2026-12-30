package ru.granit.diary.core.model.calculator

import kotlin.test.Test
import kotlin.test.assertEquals
import ru.granit.diary.core.model.entity.FinalGrade

class HonorCertificateCalculatorTest {

    private fun fg(subj: String, value: Int, code: String = "3011") = FinalGrade(
        subjectId = subj,
        subjectName = subj,
        periodId = "arch_2025_year",
        value = value,
        rawValue = value.toString(),
        estimateTypeCode = code,
    )

    @Test
    fun `all fives yields RED_EXCELLENT preferring final 3013 over yearly 3011`() {
        val result = HonorCertificateCalculator.evaluate(
            mapOf(
                "Алгебра" to listOf(fg("Алгебра", 4, "3011"), fg("Алгебра", 5, "3013")),
                "Физика" to listOf(fg("Физика", 5, "3011")),
            ),
        )
        assertEquals(CertificateStatus.RED_EXCELLENT, result.status)
        assertEquals(2, result.fives)
        assertEquals(0, result.fours)
    }

    @Test
    fun `up to two fours yields SILVER_CHANCE and lists subjects`() {
        val result = HonorCertificateCalculator.evaluate(
            mapOf(
                "Алгебра" to listOf(fg("Алгебра", 5)),
                "Химия" to listOf(fg("Химия", 4)),
                "Физика" to listOf(fg("Физика", 4)),
            ),
        )
        assertEquals(CertificateStatus.SILVER_CHANCE, result.status)
        assertEquals(listOf("Физика", "Химия"), result.subjectsToImprove)
    }

    @Test
    fun `grade 1 yields NEEDS_WORK`() {
        val result = HonorCertificateCalculator.evaluate(
            mapOf(
                "Алгебра" to listOf(fg("Алгебра", 5)),
                "Физкультура" to listOf(fg("Физкультура", 1)),
            ),
        )
        assertEquals(CertificateStatus.NEEDS_WORK, result.status)
        assertEquals(1, result.ones)
    }
}
