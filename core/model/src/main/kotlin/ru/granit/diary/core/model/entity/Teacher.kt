package ru.granit.diary.core.model.entity

/**
 * Профиль учителя, полученный из /api/journal/teacher/list.
 */
data class Teacher(
    val id: String,
    val fullName: String,
    val positionName: String? = null,
    val subjects: List<String> = emptyList(),
)
