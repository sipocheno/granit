package ru.granit.diary.core.model.calculator

import java.time.DayOfWeek
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.certificatePriority

/**
 * Вспомогательные расчёты детализированных срезов аналитики (предметы, время, ДЗ, рычаги роста).
 */
internal object AnalyticsDetailsCalculator {
    val RU_LOCALE: Locale = Locale.forLanguageTag("ru-RU")

    fun computeGoodStreaks(numericSorted: List<Grade>): Pair<Int, Int> {
        var bestStreak = 0
        var running = 0
        for (g in numericSorted) {
            if ((g.value ?: 0) >= 4) {
                running++
                if (running > bestStreak) bestStreak = running
            } else {
                running = 0
            }
        }
        return running to bestStreak
    }

    private fun bestFinalPerSubject(
        finalGrades: List<FinalGrade>,
        keySelector: (FinalGrade) -> String,
    ): Map<String, FinalGrade> = finalGrades
        .groupBy(keySelector)
        .mapValues { (_, list) ->
            list.filter { it.value != null }.minByOrNull { it.certificatePriority }
                ?: list.minBy { it.certificatePriority }
        }

    fun computeSubjectStats(
        grades: List<Grade>,
        finalGrades: List<FinalGrade>,
        roundingThreshold: Double,
        offset: Double,
    ): List<SubjectAnalytics> {
        val finalBySubjectId = bestFinalPerSubject(finalGrades) { it.subjectId }
        val finalByName = bestFinalPerSubject(finalGrades) { it.subjectName.lowercase(RU_LOCALE) }
        return grades
            .groupBy { it.subjectId }
            .map { (subjectId, list) ->
                val name = list.first().subjectName
                val summary = GradeCalculator.summarize(list, roundingThreshold = roundingThreshold)
                val official = finalBySubjectId[subjectId]?.value
                    ?: finalByName[name.lowercase(RU_LOCALE)]?.value
                val avg = summary.average
                val delta = avg?.let {
                    val proj = GradeCalculator.projectFinalGrade(it, offset)
                    when {
                        summary.borderStatus == BorderStatus.CHANCE_UP -> (proj + offset) - it
                        summary.borderStatus == BorderStatus.RISK_DOWN && proj >= 3 -> it - ((proj - 1) + offset)
                        else -> null
                    }
                }
                SubjectAnalytics(
                    subjectId = subjectId,
                    subjectName = name,
                    average = avg,
                    projectedFinal = summary.projectedFinal,
                    officialFinal = official,
                    gradesCount = summary.totalCount,
                    fivesCount = summary.distribution.count5,
                    twosCount = summary.distribution.count2,
                    absencesCount = list.count { it.isUnexcusedAbsence },
                    excusedAbsencesCount = list.count { it.isExcusedAbsence },
                    latesCount = list.count { it.isLate },
                    remarksCount = list.count { it.isRemark },
                    borderStatus = summary.borderStatus,
                    deltaToThreshold = delta,
                )
            }
    }

    fun computeWeekdays(grades: List<Grade>, activeLessons: List<Lesson>): List<WeekdayAnalytics> {
        val baseDays = DayOfWeek.entries.filter { dow ->
            dow != DayOfWeek.SUNDAY ||
                activeLessons.any { it.date.dayOfWeek == dow } ||
                grades.any { it.date.dayOfWeek == dow }
        }
        return baseDays.map { dow ->
            val dowGrades = grades.filter { it.date.dayOfWeek == dow }
            val dowLessons = activeLessons.count { it.date.dayOfWeek == dow }
            val dowNumeric = dowGrades.filter { it.isNumeric }
            WeekdayAnalytics(
                dayOfWeek = dow,
                shortLabel = dow.getDisplayName(TextStyle.SHORT, RU_LOCALE).replaceFirstChar { it.titlecase(RU_LOCALE) },
                averageGrade = GradeCalculator.calculateAverage(dowNumeric),
                gradesCount = dowNumeric.size,
                absencesCount = dowGrades.count { it.isUnexcusedAbsence },
                remarksCount = dowGrades.count { it.isRemark },
                lessonsCount = dowLessons,
            )
        }
    }

    fun computeMonths(grades: List<Grade>): List<MonthAnalytics> = grades
        .groupBy { YearMonth.from(it.date) }
        .toSortedMap()
        .map { (ym, list) ->
            val monthName = ym.month.getDisplayName(TextStyle.FULL_STANDALONE, RU_LOCALE)
                .replaceFirstChar { it.titlecase(RU_LOCALE) }
            MonthAnalytics(
                yearMonth = ym,
                label = monthName,
                average = GradeCalculator.calculateAverage(list),
                gradesCount = list.count { it.isNumeric },
                absencesCount = list.count { it.isUnexcusedAbsence },
                remarksCount = list.count { it.isRemark },
            )
        }

    fun computeWorkTypes(numericSorted: List<Grade>): List<WorkTypeAnalytics> = numericSorted
        .groupBy { (it.workType?.trim()).orEmpty().ifEmpty { "Без категории" } }
        .mapNotNull { (type, list) ->
            val avg = GradeCalculator.calculateAverage(list) ?: return@mapNotNull null
            WorkTypeAnalytics(workType = type, average = avg, count = list.size)
        }
        .sortedByDescending { it.count }
        .take(6)

    fun computeFinalSummary(
        finalGrades: List<FinalGrade>,
        subjectStats: List<SubjectAnalytics>,
    ): FinalGradesSummary? {
        if (finalGrades.isEmpty()) return null
        var c5 = 0
        var c4 = 0
        var c3 = 0
        var c2 = 0
        var c1 = 0
        var matching = 0
        var higher = 0
        var lower = 0
        val statsById = subjectStats.associateBy { it.subjectId }
        val statsByName = subjectStats.associateBy { it.subjectName.lowercase(RU_LOCALE) }
        val bestFinals = bestFinalPerSubject(finalGrades) {
            it.subjectId.ifBlank { it.subjectName.lowercase(RU_LOCALE) }
        }.values
        for (fg in bestFinals) {
            val v = fg.value ?: continue
            when (v) {
                5 -> c5++
                4 -> c4++
                3 -> c3++
                2 -> c2++
                1 -> c1++
            }
            val proj = (statsById[fg.subjectId] ?: statsByName[fg.subjectName.lowercase(RU_LOCALE)])?.projectedFinal
            if (proj != null) {
                when {
                    v == proj -> matching++
                    v > proj -> higher++
                    else -> lower++
                }
            }
        }
        return FinalGradesSummary(
            distribution = GradeDistribution(c5, c4, c3, c2, c1),
            matchingProjected = matching,
            higherThanProjected = higher,
            lowerThanProjected = lower,
        )
    }

    fun computeUpgradeLevers(grades: List<Grade>, roundingThreshold: Double): List<UpgradeLever> = grades
        .groupBy { it.subjectId }
        .mapNotNull { (subjectId, list) ->
            val summary = GradeCalculator.summarize(list, roundingThreshold = roundingThreshold)
            val avg = summary.average ?: return@mapNotNull null
            val proj = summary.projectedFinal ?: return@mapNotNull null
            val target = summary.targetGrade ?: return@mapNotNull null
            val needed = summary.neededFives ?: return@mapNotNull null
            if (needed in 1..6) {
                UpgradeLever(
                    subjectId = subjectId,
                    subjectName = list.first().subjectName,
                    currentAverage = avg,
                    currentProjected = proj,
                    targetGrade = target,
                    neededFives = needed,
                )
            } else {
                null
            }
        }
        .sortedWith(compareBy<UpgradeLever> { it.neededFives }.thenByDescending { it.currentAverage })
        .take(6)

    fun computeSubjectTrends(grades: List<Grade>): List<SubjectTrendSeries> = grades
        .groupBy { it.subjectId }
        .mapNotNull { (subjectId, list) ->
            val pts = GradeCalculator.runningAverages(list)
            if (pts.size < 2) return@mapNotNull null
            SubjectTrendSeries(
                subjectId = subjectId,
                subjectName = list.first().subjectName,
                points = pts,
            )
        }
        .sortedByDescending { it.points.size }

    fun computeAttendanceCorrelation(grades: List<Grade>): AttendanceCorrelation? {
        val afterAbsValues = mutableListOf<Int>()
        val noAbsValues = mutableListOf<Int>()
        grades.groupBy { it.subjectId }.values.forEach { subjGrades ->
            var sawAbsence = false
            for (day in subjGrades.groupBy { it.date }.toSortedMap().values) {
                if (day.any { it.isUnexcusedAbsence }) {
                    // Внутри дня порядок неизвестен. Учитываем пропуск со следующего дня.
                    sawAbsence = true
                    continue
                }
                val values = day.filter { it.isNumeric }.mapNotNull { it.value }
                if (values.isEmpty()) continue
                if (sawAbsence) {
                    // При нескольких оценках нельзя определить первую после пропуска.
                    values.singleOrNull()?.let { afterAbsValues += it }
                    sawAbsence = false
                } else {
                    noAbsValues += values
                }
            }
        }
        return if (afterAbsValues.size >= 2 && noAbsValues.size >= 2) {
            AttendanceCorrelation(
                avgAfterAbsence = afterAbsValues.average(),
                countAfterAbsence = afterAbsValues.size,
                avgWithoutAbsence = noAbsValues.average(),
                countWithoutAbsence = noAbsValues.size,
            )
        } else {
            null
        }
    }

    fun computeHomeworkLoad(homeworks: List<Homework>): Triple<Int, Int, List<HomeworkSubjectLoad>> {
        val meaningful = homeworks.filter { it.isMeaningful }
        val topSubjects = meaningful
            .groupBy { it.subjectName }
            .map { (name, list) ->
                HomeworkSubjectLoad(
                    subjectName = name,
                    total = list.size,
                    completed = list.count { it.isCompleted },
                )
            }
            .sortedByDescending { it.total }
            .take(5)
        return Triple(meaningful.size, meaningful.count { it.isCompleted }, topSubjects)
    }
}
