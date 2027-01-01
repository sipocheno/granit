package ru.granit.diary.core.model.entity

import java.time.LocalDate
import java.time.LocalTime

/**
 * Урок в расписании на конкретную дату.
 */
data class Lesson(
    val id: String,
    val date: LocalDate,
    val number: Int,
    val startTime: LocalTime?,
    val endTime: LocalTime?,
    val subjectId: String,
    val subjectName: String,
    val teacherName: String? = null,
    val room: String? = null,
    val topic: String? = null,
    val grades: List<Grade> = emptyList(),
    val homework: Homework? = null,
    val isCancelled: Boolean = false,
) {
    fun isOngoingAt(now: LocalTime): Boolean =
        startTime != null && endTime != null && now >= startTime && now < endTime
}
