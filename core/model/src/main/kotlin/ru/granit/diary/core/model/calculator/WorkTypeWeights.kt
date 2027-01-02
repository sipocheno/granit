package ru.granit.diary.core.model.calculator

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Правила и разрешение пользовательских коэффициентов по типам работ.
 * Приоритет: индивидуальное переопределение оценки -> коэффициент типа работы -> вес портала (1.0).
 */
object WorkTypeWeights {
    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")
    private val TEST_WORD_REGEX = Regex("""(?<![а-яё])тест""", RegexOption.IGNORE_CASE)

    val PRESET_WEIGHTS: List<Double> = listOf(1.0, 1.3, 1.5, 2.0, 3.0)

    private val DEFAULT_WEIGHT_RULES: List<Pair<String, Double>> = listOf(
        "административная контрольная работа" to 1.5,
        "контрольная практическая работа" to 1.5,
        "административная контрольная" to 1.5,
        "дифференцированный зачет" to 1.5,
        "контрольный диктант" to 1.5,
        "самостоятельная работа" to 1.2,
        "работа над ошибками" to 1.0,
        "лабораторная работа" to 1.3,
        "практическая работа" to 1.3,
        "проверочная работа" to 1.3,
        "дистанционный урок" to 1.0,
        "контрольная работа" to 1.5,
        "классное сочинение" to 1.5,
        "домашнее сочинение" to 1.4,
        "словарный диктант" to 1.4,
        "домашнее задание" to 1.0,
        "ведение тетради" to 1.0,
        "работа на уроке" to 1.0,
        "срезовая работа" to 1.3,
        "чтение наизусть" to 1.0,
        "аудирование" to 1.4,
        "изложение" to 1.4,
        "викторина" to 1.0,
        "зачет" to 1.5,
        "тест" to 1.0,
    ).sortedByDescending { it.first.length }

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
        workType.trim().lowercase(RU_LOCALE).replace('ё', 'е').replace(Regex("\\s+"), " ")

    private fun defaultWeightOrNull(workType: String?): Double? {
        val key = workType?.let(::normalize).orEmpty()
        if (key.isEmpty()) return null
        return DEFAULT_WEIGHT_RULES.firstOrNull { (phrase, _) ->
            if (phrase == "тест") TEST_WORD_REGEX.containsMatchIn(key) else phrase in key
        }?.second
    }

    fun defaultWeightFor(workType: String?): Double =
        defaultWeightOrNull(workType) ?: 1.0

    fun resolveWeight(
        workType: String?,
        portalWeight: Double,
        workTypeWeights: Map<String, Double>,
        gradeOverrideWeight: Double? = null,
        useDefaultTypeWeights: Boolean = true,
    ): Double {
        if (gradeOverrideWeight != null && gradeOverrideWeight.isFinite() && gradeOverrideWeight > 0.0) {
            return gradeOverrideWeight
        }
        val key = workType?.let(::normalize).orEmpty()
        if (key.isNotEmpty()) {
            val mapped = workTypeWeights[key]
                ?: workTypeWeights.entries.firstOrNull { normalize(it.key) == key }?.value
            if (mapped != null && mapped.isFinite() && mapped > 0.0) return mapped
        }
        return if (useDefaultTypeWeights) {
            defaultWeightOrNull(workType) ?: portalWeight.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        } else {
            1.0
        }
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
        val safe = if (weight.isFinite() && weight > 0.0) weight else 1.0
        val nearestInt = safe.roundToInt()
        val rounded = if (abs(safe - nearestInt) < 0.01) {
            nearestInt.toString()
        } else {
            String.format(RU_LOCALE, "%.1f", safe)
        }
        return "×$rounded"
    }
}
