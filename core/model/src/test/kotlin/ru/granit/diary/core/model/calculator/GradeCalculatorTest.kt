package ru.granit.diary.core.model.calculator

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ru.granit.diary.core.model.entity.Grade

class GradeCalculatorTest {

    private fun grade(
        id: String,
        value: Int?,
        weight: Double = 1.0,
        day: Int = 1,
        raw: String = value?.toString() ?: "н",
    ) = Grade(
        id = id,
        subjectId = "math",
        subjectName = "Алгебра",
        date = LocalDate.of(2026, 12, day),
        value = value,
        rawValue = raw,
        weight = weight,
    )

    @Test
    fun `empty grades return null average and empty hint`() {
        val summary = GradeCalculator.summarize(emptyList())
        assertNull(summary.average)
        assertNull(summary.projectedFinal)
        assertEquals(0, summary.totalCount)
        assertEquals("Пока нет оценок за выбранный период", summary.hint)
    }

    @Test
    fun `attendance marks are ignored in average and distribution`() {
        val grades = listOf(
            grade("1", 5),
            grade("2", null, raw = "н"),
            grade("3", 4),
            grade("4", null, raw = "б"),
        )
        val summary = GradeCalculator.summarize(grades)
        assertEquals(4.5, summary.average)
        assertEquals(5, summary.projectedFinal)
        assertEquals(2, summary.totalCount)
        assertEquals(GradeDistribution(count5 = 1, count4 = 1), summary.distribution)
    }

    @Test
    fun `threshold rounding handles floating point boundary accurately`() {
        val grades = listOf(grade("1", 5), grade("2", 5), grade("3", 5), grade("4", 4), grade("5", 4))
        // 23 / 5 = 4.6
        val at460 = GradeCalculator.summarize(grades, roundingThreshold = 4.60)
        assertEquals(5, at460.projectedFinal)
        assertEquals(0, at460.safetyMarginCount)
        assertEquals("Пограничная 5: следующая четвёрка снизит итог до 4", at460.hint)

        val at465 = GradeCalculator.summarize(grades, roundingThreshold = 4.65)
        assertEquals(4, at465.projectedFinal)
        assertEquals(1, at465.neededFives)
        assertEquals("До 5 не хватает 1 пятёрки", at465.hint)
    }

    @Test
    fun `needed fives calculation matches exact simulation`() {
        val grades = listOf(grade("1", 4), grade("2", 4), grade("3", 4), grade("4", 4))
        // 16 / 4 = 4.0; need (16 + 5n) / (4 + n) >= 4.5 -> n >= 4
        val summary = GradeCalculator.summarize(grades, roundingThreshold = 4.50)
        assertEquals(4, summary.projectedFinal)
        assertEquals(4, summary.neededFives)
        assertEquals("До 5 не хватает 4 пятёрок", summary.hint)
    }

    @Test
    fun `safety margin for confident five is accurate`() {
        val grades = listOf(grade("1", 5), grade("2", 5), grade("3", 5))
        // (15 + 4*3) / (3 + 3) = 4.50; 4 fours -> 31/7 = 4.43
        val summary = GradeCalculator.summarize(grades, roundingThreshold = 4.50)
        assertEquals(5, summary.projectedFinal)
        assertEquals(3, summary.safetyMarginCount)
        assertEquals(BorderStatus.STABLE, summary.borderStatus)
        assertEquals("Уверенная 5, запас: 3 четвёрки", summary.hint)
    }

    @Test
    fun `safety margin is capped at simulation limit`() {
        val grades = List(300) { grade(it.toString(), 5) }
        val summary = GradeCalculator.summarize(grades, roundingThreshold = 4.50)
        assertEquals(5, summary.projectedFinal)
        assertEquals(200, summary.safetyMarginCount)
        assertEquals("Уверенная 5, запас: ≥ 200 четвёрок", summary.hint)
    }

    @Test
    fun `borderline chance up and risk down statuses work within 0_15`() {
        assertEquals(BorderStatus.CHANCE_UP, GradeCalculator.borderStatus(4.35, 4.50))
        assertEquals(BorderStatus.CHANCE_UP, GradeCalculator.borderStatus(4.49, 4.50))
        assertEquals(BorderStatus.STABLE, GradeCalculator.borderStatus(4.34, 4.50))
        assertEquals(BorderStatus.RISK_DOWN, GradeCalculator.borderStatus(4.50, 4.50))
        assertEquals(BorderStatus.RISK_DOWN, GradeCalculator.borderStatus(4.65, 4.50))
        assertEquals(BorderStatus.STABLE, GradeCalculator.borderStatus(4.66, 4.50))
    }

    @Test
    fun `excluded and virtual grades update summary immediately`() {
        val grades = listOf(grade("1", 5), grade("2", 3), grade("3", 4))
        val baseline = GradeCalculator.summarize(grades, roundingThreshold = 4.50)
        assertEquals(4.0, baseline.average)
        assertEquals(4, baseline.projectedFinal)

        val fixed = GradeCalculator.summarize(
            grades = grades,
            roundingThreshold = 4.50,
            excludedGradeIds = setOf("2"),
            virtualGrades = listOf(5),
        )
        // (5 + 4 + 5) / 3 = 4.666...
        assertNotNull(fixed.average)
        assertTrue(fixed.average > 4.66)
        assertEquals(5, fixed.projectedFinal)
    }

    @Test
    fun `weighted grades are calculated properly`() {
        val grades = listOf(
            grade("1", 5, weight = 2.0),
            grade("2", 3, weight = 1.0),
        )
        // (10 + 3) / 3 = 4.333...
        val avg = GradeCalculator.calculateAverage(grades)
        assertNotNull(avg)
        assertEquals(13.0 / 3.0, avg, 1e-9)
    }

    @Test
    fun `running averages returns chronologically ordered points`() {
        val grades = listOf(
            grade("b", 4, day = 5),
            grade("a", 5, day = 2),
            grade("skip", null, day = 3),
            grade("c", 3, day = 8),
        )
        val points = GradeCalculator.runningAverages(grades)
        assertEquals(3, points.size)
        assertEquals(5.0, points[0].average, 1e-9)
        assertEquals(4.5, points[1].average, 1e-9)
        assertEquals(4.0, points[2].average, 1e-9)
    }

    @Test
    fun `non-finite weights fall back safely to 1_0`() {
        val grades = listOf(
            grade("1", 5, weight = Double.NaN),
            grade("2", 3, weight = Double.POSITIVE_INFINITY),
            grade("3", 4, weight = -2.0),
        )
        val summary = GradeCalculator.summarize(grades)
        assertNotNull(summary.average)
        assertEquals(4.0, summary.average, 1e-9)
    }

    @Test
    fun `threshold 4_40 is respected without clamping to 4_50`() {
        assertEquals(0.40, GradeCalculator.normalizeOffset(4.40), 1e-9)
        assertEquals(5, GradeCalculator.projectFinalGrade(4.40, roundingThreshold = 4.40))
        assertEquals(4, GradeCalculator.projectFinalGrade(4.39, roundingThreshold = 4.40))
        assertEquals(4, GradeCalculator.projectFinalGrade(3.40, roundingThreshold = 4.40))
        assertEquals(3, GradeCalculator.projectFinalGrade(2.40, roundingThreshold = 4.40))
        assertEquals(2, GradeCalculator.projectFinalGrade(2.39, roundingThreshold = 4.40))
    }

    @Test
    fun `non-finite rounding thresholds fall back to 0_50`() {
        assertEquals(0.50, GradeCalculator.normalizeOffset(Double.NaN), 1e-9)
        assertEquals(0.50, GradeCalculator.normalizeOffset(Double.POSITIVE_INFINITY), 1e-9)
        assertEquals(0.50, GradeCalculator.normalizeOffset(Double.NEGATIVE_INFINITY), 1e-9)
    }
}
