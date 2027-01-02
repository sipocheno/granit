package ru.granit.diary.core.model.calculator

import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor
import ru.granit.diary.core.model.entity.Grade

enum class BorderStatus {
    STABLE,
    CHANCE_UP,
    RISK_DOWN,
}

data class GradeDistribution(
    val count5: Int = 0,
    val count4: Int = 0,
    val count3: Int = 0,
    val count2: Int = 0,
    val count1: Int = 0,
) {
    val total: Int get() = count5 + count4 + count3 + count2 + count1
}

data class AveragePoint(
    val index: Int,
    val date: LocalDate,
    val average: Double,
    val gradeValue: Int,
)

data class VirtualGrade(
    val value: Int,
    val weight: Double = 1.0,
)

data class GradeSummary(
    val average: Double?,
    val projectedFinal: Int?,
    val roundingOffset: Double,
    val borderStatus: BorderStatus,
    val targetGrade: Int?,
    val neededFives: Int?,
    val neededFours: Int?,
    val neededThrees: Int?,
    val safetyMarginCount: Int?,
    val safetyMarginGradeValue: Int?,
    val hint: String,
    val distribution: GradeDistribution,
    val totalCount: Int,
)

/**
 * Чистый калькулятор оценок: средний балл (с учётом весов), порог округления,
 * симуляция исправления/добавления оценок, прогноз и запас до снижения.
 */
object GradeCalculator {

    const val DEFAULT_ROUNDING_THRESHOLD: Double = 4.50
    const val BORDER_ZONE_DELTA: Double = 0.15
    private const val EPSILON: Double = 1e-9
    // Единый предел симуляции: потребность за пределом — null, запас на пределе — нижняя граница.
    private const val MAX_SIMULATION_COUNT: Int = 200

    /**
     * Преобразует порог округления (например, 4.40, 4.50, 4.60, 4.65 или 0.60)
     * в дробное смещение в диапазоне 0.40..0.95.
     */
    fun normalizeOffset(threshold: Double): Double {
        if (!threshold.isFinite()) return 0.50
        val raw = if (threshold >= 1.0) threshold - floor(threshold) else threshold
        return if (raw.isFinite()) raw.coerceIn(0.40, 0.95) else 0.50
    }

    /**
     * Вычисляет взвешенную сумму и суммарный вес оценок (с учётом исключённых и виртуальных оценок 1..5).
     */
    fun accumulateWeighted(
        grades: List<Grade>,
        excludedGradeIds: Set<String> = emptySet(),
        virtualGrades: List<VirtualGrade> = emptyList(),
    ): Pair<Double, Double> {
        var weightedSum = 0.0
        var totalWeight = 0.0
        for (grade in grades) {
            if (grade.id in excludedGradeIds) continue
            val value = grade.value ?: continue
            if (value !in 1..5) continue
            val weight = safeWeight(grade.weight)
            weightedSum += value * weight
            totalWeight += weight
        }
        for (virtual in virtualGrades) {
            if (virtual.value !in 1..5) continue
            val w = safeWeight(virtual.weight)
            weightedSum += virtual.value * w
            totalWeight += w
        }
        return weightedSum to totalWeight
    }

    /**
     * Возвращает итоговую оценку (2..5) для заданного среднего балла и порога (оценки 1..5 учитываются в среднем).
     */
    fun projectFinalGrade(average: Double, roundingThreshold: Double = DEFAULT_ROUNDING_THRESHOLD): Int {
        val offset = normalizeOffset(roundingThreshold)
        return when {
            average >= 4.0 + offset - EPSILON -> 5
            average >= 3.0 + offset - EPSILON -> 4
            average >= 2.0 + offset - EPSILON -> 3
            else -> 2
        }
    }

    /**
     * Вычисляет средний балл с учётом весов, исключённых реальных оценок и виртуальных оценок с коэффициентами.
     */
    fun calculateAverage(
        grades: List<Grade>,
        excludedGradeIds: Set<String> = emptySet(),
        virtualGrades: List<Int> = emptyList(),
    ): Double? = calculateAverageWeighted(
        grades = grades,
        excludedGradeIds = excludedGradeIds,
        virtualGrades = virtualGrades.map { VirtualGrade(it, 1.0) },
    )

    private fun safeWeight(weight: Double): Double =
        if (weight.isFinite() && weight > 0.0) weight else 1.0

    fun calculateAverageWeighted(
        grades: List<Grade>,
        excludedGradeIds: Set<String> = emptySet(),
        virtualGrades: List<VirtualGrade> = emptyList(),
    ): Double? {
        val (weightedSum, totalWeight) = accumulateWeighted(grades, excludedGradeIds, virtualGrades)
        if (totalWeight <= 0.0) return null
        return weightedSum / totalWeight
    }

    /**
     * Строит распределение оценок (5/4/3/2/1) с учётом исключений и виртуальных оценок.
     */
    fun distribution(
        grades: List<Grade>,
        excludedGradeIds: Set<String> = emptySet(),
        virtualGrades: List<Int> = emptyList(),
    ): GradeDistribution {
        var c5 = 0
        var c4 = 0
        var c3 = 0
        var c2 = 0
        var c1 = 0

        for (grade in grades) {
            if (grade.id in excludedGradeIds) continue
            when (grade.value) {
                5 -> c5++
                4 -> c4++
                3 -> c3++
                2 -> c2++
                1 -> c1++
            }
        }
        for (value in virtualGrades) {
            when (value) {
                5 -> c5++
                4 -> c4++
                3 -> c3++
                2 -> c2++
                1 -> c1++
            }
        }
        return GradeDistribution(count5 = c5, count4 = c4, count3 = c3, count2 = c2, count1 = c1)
    }

    /**
     * Вычисляет минимальное количество оценок [gradeToAdd] (весом 1.0),
     * необходимых для достижения целевой итоговой оценки [targetFinal].
     * Если цель недостижима в пределах [MAX_SIMULATION_COUNT], возвращает null.
     */
    fun calculateNeeded(
        weightedSum: Double,
        totalWeight: Double,
        targetFinal: Int,
        gradeToAdd: Int,
        roundingThreshold: Double = DEFAULT_ROUNDING_THRESHOLD,
    ): Int? {
        if (totalWeight <= 0.0 || targetFinal !in 3..5 || gradeToAdd !in 3..5) return null
        val offset = normalizeOffset(roundingThreshold)
        val goalAverage = (targetFinal - 1) + offset

        if (weightedSum / totalWeight >= goalAverage - EPSILON) return 0
        if (gradeToAdd <= goalAverage + EPSILON) return null

        val rawNeeded = (goalAverage * totalWeight - weightedSum) / (gradeToAdd - goalAverage)
        var count = ceil(rawNeeded - EPSILON).toInt().coerceAtLeast(1)

        // Защита от погрешностей IEEE-754 на точной границе.
        while (count > 1 && (weightedSum + (count - 1) * gradeToAdd) / (totalWeight + count - 1) >= goalAverage - EPSILON) {
            count--
        }
        while (count <= MAX_SIMULATION_COUNT && (weightedSum + count * gradeToAdd) / (totalWeight + count) < goalAverage - EPSILON) {
            count++
        }
        return count.takeIf { it <= MAX_SIMULATION_COUNT }
    }

    /**
     * Вычисляет запас: сколько подряд оценок [droppingGradeValue] (весом 1.0)
     * можно получить без снижения текущей прогнозируемой итоговой оценки [currentFinal].
     * Результат ограничен [MAX_SIMULATION_COUNT]; значение на пределе означает запас не меньше него.
     */
    fun calculateSafetyMargin(
        weightedSum: Double,
        totalWeight: Double,
        currentFinal: Int,
        droppingGradeValue: Int,
        roundingThreshold: Double = DEFAULT_ROUNDING_THRESHOLD,
    ): Int {
        if (totalWeight <= 0.0 || currentFinal !in 3..5) return 0
        val offset = normalizeOffset(roundingThreshold)
        val minKeepAverage = (currentFinal - 1) + offset

        if (weightedSum / totalWeight < minKeepAverage - EPSILON) return 0
        if (droppingGradeValue >= minKeepAverage - EPSILON) return MAX_SIMULATION_COUNT

        val rawMargin = (weightedSum - minKeepAverage * totalWeight) / (minKeepAverage - droppingGradeValue)
        var count = floor(rawMargin + EPSILON).toInt().coerceIn(0, MAX_SIMULATION_COUNT)

        while (count > 0 && (weightedSum + count * droppingGradeValue) / (totalWeight + count) < minKeepAverage - EPSILON) {
            count--
        }
        while (count < MAX_SIMULATION_COUNT && (weightedSum + (count + 1) * droppingGradeValue) / (totalWeight + count + 1) >= minKeepAverage - EPSILON) {
            count++
        }
        return count
    }

    /**
     * Определяет пограничный статус среднего балла (в пределах ±0.15 от порога округления).
     */
    fun borderStatus(
        average: Double,
        roundingThreshold: Double = DEFAULT_ROUNDING_THRESHOLD,
    ): BorderStatus {
        val offset = normalizeOffset(roundingThreshold)
        val projected = projectFinalGrade(average, offset)

        if (projected < 5) {
            val nextThreshold = projected + offset
            if (nextThreshold - average <= BORDER_ZONE_DELTA + EPSILON) {
                return BorderStatus.CHANCE_UP
            }
        }
        if (projected >= 3) {
            val keepThreshold = (projected - 1) + offset
            if (average - keepThreshold <= BORDER_ZONE_DELTA + EPSILON) {
                return BorderStatus.RISK_DOWN
            }
        }
        return BorderStatus.STABLE
    }

    /**
     * Формирует полную сводку и русскоязычную подсказку по оценкам предмета.
     */
    fun summarize(
        grades: List<Grade>,
        roundingThreshold: Double = DEFAULT_ROUNDING_THRESHOLD,
        excludedGradeIds: Set<String> = emptySet(),
        virtualGrades: List<Int> = emptyList(),
    ): GradeSummary = summarizeWeighted(
        grades = grades,
        roundingThreshold = roundingThreshold,
        excludedGradeIds = excludedGradeIds,
        virtualGrades = virtualGrades.map { VirtualGrade(it, 1.0) },
    )

    fun summarizeWeighted(
        grades: List<Grade>,
        roundingThreshold: Double = DEFAULT_ROUNDING_THRESHOLD,
        excludedGradeIds: Set<String> = emptySet(),
        virtualGrades: List<VirtualGrade> = emptyList(),
    ): GradeSummary {
        val offset = normalizeOffset(roundingThreshold)
        val (weightedSum, totalWeight) = accumulateWeighted(grades, excludedGradeIds, virtualGrades)

        val dist = distribution(grades, excludedGradeIds, virtualGrades.map { it.value })
        if (totalWeight <= 0.0) {
            return GradeSummary(
                average = null,
                projectedFinal = null,
                roundingOffset = offset,
                borderStatus = BorderStatus.STABLE,
                targetGrade = null,
                neededFives = null,
                neededFours = null,
                neededThrees = null,
                safetyMarginCount = null,
                safetyMarginGradeValue = null,
                hint = "Пока нет оценок за выбранный период",
                distribution = dist,
                totalCount = 0,
            )
        }

        val average = weightedSum / totalWeight
        val projected = projectFinalGrade(average, offset)
        val status = borderStatus(average, offset)
        val target = (projected + 1).takeIf { projected < 5 }

        val needed5 = target?.let { calculateNeeded(weightedSum, totalWeight, it, 5, offset) }
        val needed4 = target?.let { calculateNeeded(weightedSum, totalWeight, it, 4, offset) }
        val needed3 = target?.let { calculateNeeded(weightedSum, totalWeight, it, 3, offset) }

        val marginGradeValue = if (projected >= 3) projected - 1 else null
        val marginCount = marginGradeValue?.let {
            calculateSafetyMargin(weightedSum, totalWeight, projected, it, offset)
        }

        val hint = buildHint(
            projected = projected,
            target = target,
            needed5 = needed5,
            needed4 = needed4,
            marginCount = marginCount,
            marginGradeValue = marginGradeValue,
            borderStatus = status,
        )

        return GradeSummary(
            average = average,
            projectedFinal = projected,
            roundingOffset = offset,
            borderStatus = status,
            targetGrade = target,
            neededFives = needed5,
            neededFours = needed4,
            neededThrees = needed3,
            safetyMarginCount = marginCount,
            safetyMarginGradeValue = marginGradeValue,
            hint = hint,
            distribution = dist,
            totalCount = dist.total,
        )
    }

    /**
     * Строит временной ряд динамики среднего балла для графика.
     */
    fun runningAverages(grades: List<Grade>): List<AveragePoint> {
        val numericSorted = grades
            .filter { it.isNumeric }
            .sortedWith(compareBy<Grade> { it.date }.thenBy { it.id })

        var weightedSum = 0.0
        var totalWeight = 0.0
        return numericSorted.mapIndexed { index, grade ->
            val value = requireNotNull(grade.value)
            val weight = safeWeight(grade.weight)
            weightedSum += value * weight
            totalWeight += weight
            AveragePoint(
                index = index,
                date = grade.date,
                average = weightedSum / totalWeight,
                gradeValue = value,
            )
        }
    }

    private fun buildHint(
        projected: Int,
        target: Int?,
        needed5: Int?,
        needed4: Int?,
        marginCount: Int?,
        marginGradeValue: Int?,
        borderStatus: BorderStatus,
    ): String {
        if (projected == 5) {
            val margin = marginCount ?: 0
            val marginPrefix = if (margin == MAX_SIMULATION_COUNT) "≥ " else ""
            return when {
                margin == 0 -> "Пограничная 5: следующая четвёрка снизит итог до 4"
                borderStatus == BorderStatus.RISK_DOWN ->
                    "Балл рядом с порогом, запас: $marginPrefix${RussianPlural.fours(margin)}"
                else -> "Уверенная 5, запас: $marginPrefix${RussianPlural.fours(margin)}"
            }
        }

        if (target != null && needed5 != null) {
            return if (target == 4 && needed4 != null && needed4 <= 15 && needed4 != needed5) {
                "До $target не хватает ${RussianPlural.fivesGenitive(needed5)} или ${RussianPlural.foursGenitive(needed4)}"
            } else {
                "До $target не хватает ${RussianPlural.fivesGenitive(needed5)}"
            }
        }

        if (marginCount != null && marginGradeValue != null && marginCount > 0) {
            val marginPrefix = if (marginCount == MAX_SIMULATION_COUNT) "≥ " else ""
            return "Текущий прогноз — $projected, запас: $marginPrefix${RussianPlural.gradeName(marginGradeValue, marginCount)}"
        }

        return "Текущий прогноз — $projected"
    }
}
