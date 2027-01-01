package ru.granit.diary.core.model.entity

import java.time.LocalDate

/**
 * Оценка или отметка о посещаемости / зачёте.
 * Для числовых оценок [value] принимает значение 1..5.
 * Для отметок вроде «н», «б», «уп», «зач», «незач», «осв» [value] равен null,
 * а отображаемый текст лежит в [rawValue].
 */
data class Grade(
    val id: String,
    val subjectId: String,
    val subjectName: String,
    val lessonId: String? = null,
    val date: LocalDate,
    val value: Int?,
    val rawValue: String,
    val weight: Double = 1.0,
    val workType: String? = null,
    val comment: String? = null,
    val periodId: String? = null,
    val isAttendanceMark: Boolean = value == null,
) {
    val isNumeric: Boolean get() = value != null && value in 1..5
    val normalizedRaw: String get() = rawValue.trim().lowercase()
    val isAbsence: Boolean get() = normalizedRaw in ABSENCE_MARKS
    val isExcusedAbsence: Boolean get() = normalizedRaw == "б" || normalizedRaw == "уп"
    val isUnexcusedAbsence: Boolean get() = normalizedRaw == "н"
    val isLate: Boolean get() = normalizedRaw == "о"
    val isRemark: Boolean get() = normalizedRaw == "!"
    val isCredit: Boolean get() = normalizedRaw in CREDIT_MARKS
    val isNoCredit: Boolean get() = normalizedRaw in NO_CREDIT_MARKS
    val isExempt: Boolean get() = normalizedRaw in EXEMPT_MARKS
    val isSpecialMark: Boolean get() = isCredit || isNoCredit || isExempt

    val attendanceLabel: String?
        get() = when {
            normalizedRaw == "н" -> "Пропуск"
            normalizedRaw == "б" -> "Болезнь"
            normalizedRaw == "уп" -> "Уважительная причина"
            normalizedRaw == "о" -> "Опоздание"
            normalizedRaw == "!" -> "Замечание"
            isCredit -> "Зачёт"
            isNoCredit -> "Незачёт"
            isExempt -> "Освобождён"
            else -> null
        }

    companion object {
        val ABSENCE_MARKS = setOf("н", "б", "уп")
        val CREDIT_MARKS = setOf("зач", "зач.", "зачет", "зачёт", "зч")
        val NO_CREDIT_MARKS = setOf("незач", "незач.", "незачет", "незачёт", "н/з", "нз")
        val EXEMPT_MARKS = setOf("осв", "осв.", "освобожден", "освобождён", "освобождена")
    }
}

/**
 * Итоговая оценка за учебный период или учебный год (годовая, экзамен, итоговая).
 */
data class FinalGrade(
    val subjectId: String,
    val subjectName: String,
    val periodId: String,
    val value: Int?,
    val rawValue: String,
    val date: LocalDate? = null,
    val estimateTypeCode: String? = null,
    val estimateTypeName: String? = null,
)

val FinalGrade.certificatePriority: Int
    get() = when (estimateTypeCode) {
        "3013" -> 0
        "3012", "5544" -> 1
        "3011" -> 2
        else -> 3
    }
