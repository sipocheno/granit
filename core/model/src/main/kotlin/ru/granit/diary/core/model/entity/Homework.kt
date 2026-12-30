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
    val isInProgress: Boolean = false,
    val isHighPriority: Boolean = false,
    val seriesId: String? = null,
) {
    /**
     * Отсеивает пустые заглушки с портала вроде «не задано», «нет», «-», «н/з».
     * Личные задания всегда считаются значимыми.
     */
    val isMeaningful: Boolean
        get() {
            if (isPersonal) return text.isNotBlank()
            val normalized = text
                .trim()
                .lowercase()
                .trimEnd('.', '!', '?', ',', ';', ':')
                .trim()
            if (normalized.isEmpty()) return false
            if (normalized.all { it == '-' || it == '—' || it == '–' || it == '.' || it == '_' }) return false
            return normalized !in EMPTY_MARKERS
        }

    private companion object {
        val EMPTY_MARKERS = setOf(
            "нет",
            "не задано",
            "не задали",
            "ничего",
            "н/з",
            "нз",
            "б/з",
            "без дз",
            "без задания",
            "без домашнего задания",
            "нет дз",
            "дз нет",
            "отсутствует",
            "не предусмотрено",
            "нет задания",
            "no",
            "none",
        )
    }
}
