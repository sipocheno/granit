package ru.granit.diary.core.model.entity

import java.time.LocalDate

/**
 * Оценка или отметка о посещаемости.
 * Для числовых оценок [value] принимает значение 2..5.
 * Для отметок вроде «н», «б», «уп», «зач» [value] равен null, а отображаемый текст лежит в [rawValue].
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
    val isNumeric: Boolean get() = value != null && value in 2..5
    val normalizedRaw: String get() = rawValue.trim().lowercase()
    val isAbsence: Boolean get() = normalizedRaw in ABSENCE_MARKS
    val isExcusedAbsence: Boolean get() = normalizedRaw == "б" || normalizedRaw == "уп"
    val isUnexcusedAbsence: Boolean get() = normalizedRaw == "н"
    val isLate: Boolean get() = normalizedRaw == "о"
    val isRemark: Boolean get() = normalizedRaw == "!"

    val attendanceLabel: String?
        get() = when (normalizedRaw) {
            "н" -> "Пропуск"
            "б" -> "Болезнь"
            "уп" -> "Уважительная причина"
            "о" -> "Опоздание"
            "!" -> "Замечание"
            else -> null
        }

    companion object {
        val ABSENCE_MARKS = setOf("н", "б", "уп")
    }
}

/**
 * Итоговая оценка за учебный период.
 */
data class FinalGrade(
    val subjectId: String,
    val subjectName: String,
    val periodId: String,
    val value: Int?,
    val rawValue: String,
)
