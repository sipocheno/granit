package ru.granit.diary.core.model.calculator

import ru.granit.diary.core.model.entity.Lesson

/**
 * Определяет, является ли урок важной/контрольной работой по теме, ДЗ, типу оценки или заметке.
 */
object ImportantWorkDetector {
    private val RULES: List<Pair<String, String>> = listOf(
        "контрольн" to "Контрольная",
        "экзамен" to "Экзамен",
        "огэ" to "ОГЭ",
        "егэ" to "ЕГЭ",
        "впр" to "ВПР",
        "олимпиад" to "Олимпиада",
        "проверочн" to "Проверочная",
        "самостоятельн" to "Самостоятельная",
        "диктант" to "Диктант",
        "лабораторн" to "Лабораторная",
        "сочинен" to "Сочинение",
        "изложен" to "Изложение",
        "зачёт" to "Зачёт",
        "зачет" to "Зачёт",
        "тест" to "Тест",
    )

    private val TEST_WORD_REGEX = Regex("""(?<![а-яё])тест""", RegexOption.IGNORE_CASE)

    fun detectLabel(vararg texts: String?): String? {
        val combined = texts.filterNotNull().joinToString(" ").lowercase()
        if (combined.isBlank()) return null
        return RULES.firstOrNull { (stem, _) ->
            if (stem == "тест") TEST_WORD_REGEX.containsMatchIn(combined) else stem in combined
        }?.second
    }

    fun detectForLesson(lesson: Lesson, noteText: String? = null): String? {
        val workTypes = lesson.grades.mapNotNull { it.workType }.joinToString(" ")
        return detectLabel(lesson.topic, lesson.homework?.text, workTypes, noteText)
    }
}
