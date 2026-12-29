package ru.granit.diary.core.model.entity

import java.time.LocalDate

/**
 * Вложение к домашнему заданию.
 */
data class Attachment(
    val id: String,
    val title: String,
    val url: String,
    val sizeBytes: Long? = null,
)

/**
 * Домашнее задание (с портала либо личное, созданное пользователем).
 * Флаг [isCompleted] хранится локально и не затирается синхронизацией.
 */
data class Homework(
    val id: String,
    val subjectId: String,
    val subjectName: String,
    val lessonId: String? = null,
    val date: LocalDate,
    val text: String,
    val attachments: List<Attachment> = emptyList(),
    val isCompleted: Boolean = false,
    val isPersonal: Boolean = false,
)
