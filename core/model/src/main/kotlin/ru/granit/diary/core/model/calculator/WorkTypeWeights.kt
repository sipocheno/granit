package ru.granit.diary.core.model.calculator

import java.util.Locale

/**
 * Правила и разрешение пользовательских коэффициентов по типам работ.
 * Приоритет: индивидуальное переопределение оценки -> коэффициент типа работы -> вес портала (1.0).
 */
object WorkTypeWeights {
    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")

    val PRESET_WEIGHTS: List<Double> = listOf(1.0, 1.5, 2.0, 3.0)

    val DEFAULT_WORK_TYPES: List<String> = listOf(
        "Контрольная работа",
        "Проверочная работа",
        "Самостоятельная работа",
        "Лабораторная работа",
        "Диктант",
        "Сочинение",
        "Практическая работа",
        "Тест",
        "Работа на уроке",
        "Устный ответ",
        "Работа у доски",
        "Домашняя работа",
        "Проект",
    )

    fun normalize(workType: String): String =
        workType.trim().lowercase(RU_LOCALE).replace(Regex("\\s+"), " ")

    fun resolveWeight(
        workType: String?,
        portalWeight: Double,
        workTypeWeights: Map<String, Double>,
        gradeOverrideWeight: Double? = null,
    ): Double {
        if (gradeOverrideWeight != null && gradeOverrideWeight > 0.0) {
            return gradeOverrideWeight
        }
        val key = workType?.let(::normalize).orEmpty()
        if (key.isNotEmpty()) {
            val mapped = workTypeWeights[key]
                ?: workTypeWeights.entries.firstOrNull { normalize(it.key) == key }?.value
            if (mapped != null && mapped > 0.0) return mapped
        }
        return portalWeight.takeIf { it > 0.0 } ?: 1.0
    }

    /**
     * Собирает единый список отображаемых типов работ: сначала реальные из БД, затем типовые.
     */
    fun mergeWorkTypeNames(discovered: List<String>): List<String> {
        val seen = linkedMapOf<String, String>()
        for (raw in discovered) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            seen.putIfAbsent(normalize(trimmed), trimmed)
        }
        for (preset in DEFAULT_WORK_TYPES) {
            seen.putIfAbsent(normalize(preset), preset)
        }
        return seen.values.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    fun formatWeight(weight: Double): String {
        val rounded = if (kotlin.math.abs(weight - weight.toInt()) < 0.01) {
            weight.toInt().toString()
        } else {
            String.format(RU_LOCALE, "%.1f", weight)
        }
        return "×$rounded"
    }
}
