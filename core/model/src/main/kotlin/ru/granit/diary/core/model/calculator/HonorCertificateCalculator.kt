package ru.granit.diary.core.model.calculator

import ru.granit.diary.core.model.entity.FinalGrade

enum class CertificateStatus {
    RED_EXCELLENT,   // Все итоговые «5» (аттестат с отличием)
    SILVER_CHANCE,   // Нет 3/2/1 и ≤ 2 четвёрок (серебряная медаль / 11 кл.)
    GOOD,            // Нет 3/2/1, но > 2 четвёрок
    NEEDS_WORK,      // Есть 3, 2 или 1
    NO_DATA,
}

data class HonorCertificateResult(
    val status: CertificateStatus,
    val totalSubjects: Int,
    val fives: Int,
    val fours: Int,
    val threes: Int,
    val twos: Int,
    val ones: Int,
    val subjectsToImprove: List<String>,
)

/**
 * Оценка шансов на аттестат с отличием (красный аттестат / серебряная медаль)
 * по набору итоговых оценок (предпочитает итоговую «3013», иначе экзамен «3012»/«5544», иначе годовую «3011»).
 */
object HonorCertificateCalculator {

    fun evaluate(finalsBySubject: Map<String, List<FinalGrade>>): HonorCertificateResult {
        if (finalsBySubject.isEmpty()) {
            return HonorCertificateResult(CertificateStatus.NO_DATA, 0, 0, 0, 0, 0, 0, emptyList())
        }
        var fives = 0
        var fours = 0
        var threes = 0
        var twos = 0
        var ones = 0
        val toImprove = mutableListOf<String>()

        for ((subjectName, list) in finalsBySubject) {
            val best = list
                .filter { it.value != null }
                .minByOrNull { codePriorityForCertificate(it.estimateTypeCode) }
                ?: continue
            when (best.value) {
                5 -> fives++
                4 -> {
                    fours++
                    toImprove += subjectName
                }
                3 -> {
                    threes++
                    toImprove += subjectName
                }
                2 -> {
                    twos++
                    toImprove += subjectName
                }
                1 -> {
                    ones++
                    toImprove += subjectName
                }
            }
        }
        val total = fives + fours + threes + twos + ones
        if (total == 0) {
            return HonorCertificateResult(CertificateStatus.NO_DATA, 0, 0, 0, 0, 0, 0, emptyList())
        }
        val status = when {
            threes > 0 || twos > 0 || ones > 0 -> CertificateStatus.NEEDS_WORK
            fours == 0 -> CertificateStatus.RED_EXCELLENT
            fours <= 2 -> CertificateStatus.SILVER_CHANCE
            else -> CertificateStatus.GOOD
        }
        return HonorCertificateResult(
            status = status,
            totalSubjects = total,
            fives = fives,
            fours = fours,
            threes = threes,
            twos = twos,
            ones = ones,
            subjectsToImprove = toImprove.sorted(),
        )
    }

    private fun codePriorityForCertificate(code: String?): Int = when (code) {
        "3013" -> 0 // Итоговая в аттестат
        "3012", "5544" -> 1 // Экзамен
        "3011" -> 2 // Годовая
        else -> 3
    }
}
