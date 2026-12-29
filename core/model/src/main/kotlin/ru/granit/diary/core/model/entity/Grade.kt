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
