package ru.granit.diary.core.model.calculator

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson

data class SubjectAnalytics(
    val subjectId: String,
    val subjectName: String,
    val average: Double?,
    val projectedFinal: Int?,
    val officialFinal: Int?,
    val gradesCount: Int,
    val fivesCount: Int,
    val twosCount: Int,
    val absencesCount: Int,
    val excusedAbsencesCount: Int = 0,
    val latesCount: Int,
    val remarksCount: Int,
    val borderStatus: BorderStatus,
    val deltaToThreshold: Double?,
)

data class WeekdayAnalytics(
    val dayOfWeek: DayOfWeek,
    val shortLabel: String,
    val averageGrade: Double?,
    val gradesCount: Int,
    val absencesCount: Int,
    val remarksCount: Int,
    val lessonsCount: Int,
)

data class MonthAnalytics(
    val yearMonth: YearMonth,
    val label: String,
    val average: Double?,
    val gradesCount: Int,
    val absencesCount: Int,
    val remarksCount: Int,
)

data class WorkTypeAnalytics(
    val workType: String,
    val average: Double,
    val count: Int,
)

data class HomeworkSubjectLoad(
    val subjectName: String,
    val total: Int,
    val completed: Int,
)

data class FinalGradesSummary(
    val distribution: GradeDistribution,
    val matchingProjected: Int,
    val higherThanProjected: Int,
    val lowerThanProjected: Int,
)

data class DailyActivityPoint(
    val date: LocalDate,
    val gradesCount: Int,
    val absencesCount: Int,
    val remarksCount: Int,
)

data class UpgradeLever(
    val subjectId: String,
    val subjectName: String,
    val currentAverage: Double,
    val currentProjected: Int,
    val targetGrade: Int,
    val neededFives: Int,
)

data class SubjectTrendSeries(
    val subjectId: String,
    val subjectName: String,
    val points: List<AveragePoint>,
)

data class AttendanceCorrelation(
    val avgAfterAbsence: Double?,
    val countAfterAbsence: Int,
    val avgWithoutAbsence: Double?,
    val countWithoutAbsence: Int,
)

data class AnalyticsReport(
    val overallAverage: Double?,
    val weightedQualityPercent: Double?,
    val successPercent: Double?,
    val attendancePercent: Double?,
    val totalNumericGrades: Int,
    val totalLessons: Int,
    val avgLessonsPerDay: Double?,
    val busiestWeekday: WeekdayAnalytics?,
    val distribution: GradeDistribution,
    val absencesCount: Int,
    val excusedAbsencesCount: Int = 0,
    val latesCount: Int,
    val remarksCount: Int,
    val currentGoodStreak: Int,
    val bestGoodStreak: Int,
    val runningAverages: List<AveragePoint>,
    val dailyActivity: List<DailyActivityPoint>,
    val unweightedAverage: Double?,
    val upgradeLevers: List<UpgradeLever>,
    val subjectTrends: List<SubjectTrendSeries>,
    val attendanceCorrelation: AttendanceCorrelation?,
    val bestSubjects: List<SubjectAnalytics>,
    val focusSubjects: List<SubjectAnalytics>,
    val borderlineSubjects: List<SubjectAnalytics>,
    val topAbsenceSubjects: List<SubjectAnalytics>,
    val topRemarkSubjects: List<SubjectAnalytics>,
    val weekdays: List<WeekdayAnalytics>,
    val months: List<MonthAnalytics>,
    val workTypes: List<WorkTypeAnalytics>,
    val finalSummary: FinalGradesSummary?,
    val totalHomework: Int,
    val completedHomework: Int,
    val personalHomeworkCount: Int,
    val homeworkCompletionPercent: Double?,
    val topHomeworkSubjects: List<HomeworkSubjectLoad>,
    val totalTeachers: Int,
    val previousPeriodLabel: String?,
    val previousPeriodAverage: Double?,
    val averageDeltaVsPrevious: Double?,
    val periodBestDayLabel: String?,
    val periodBestDayCount: Int,
    val totalWeightSum: Double,
)

/**
 * Чистый расчёт всевозможной учебной аналитики из локальных доменных моделей.
 */
object AnalyticsCalculator {

    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")

    fun compute(
        grades: List<Grade>,
        finalGrades: List<FinalGrade>,
        lessons: List<Lesson>,
        homeworks: List<Homework>,
        teachersCount: Int,
        roundingThreshold: Double = GradeCalculator.DEFAULT_ROUNDING_THRESHOLD,
        previousPeriodLabel: String? = null,
        previousPeriodGrades: List<Grade> = emptyList(),
    ): AnalyticsReport {
        val offset = GradeCalculator.normalizeOffset(roundingThreshold)
        val overallSummary = GradeCalculator.summarize(grades, roundingThreshold = roundingThreshold)
        val numericSorted = grades
            .filter { it.isNumeric }
            .sortedWith(compareBy<Grade> { it.date }.thenBy { it.id })

        val totalNumeric = numericSorted.size
        val dist = overallSummary.distribution
        val qualityPercent = if (totalNumeric > 0) {
            (dist.count5 + dist.count4) * 100.0 / totalNumeric
        } else {
            null
        }
        val successPercent = if (totalNumeric > 0) {
            (totalNumeric - dist.count2) * 100.0 / totalNumeric
        } else {
            null
        }

        val absences = grades.count { it.isUnexcusedAbsence }
        val excusedAbsences = grades.count { it.isExcusedAbsence }
        val lates = grades.count { it.isLate }
        val remarks = grades.count { it.isRemark }
        val activeLessons = lessons.filter { !it.isCancelled }
        val totalLessons = activeLessons.size
        val uniqueDays = activeLessons.map { it.date }.distinct().size
        val avgLessonsPerDay = if (uniqueDays > 0) totalLessons.toDouble() / uniqueDays else null
        val minLessonDate = activeLessons.minOfOrNull { it.date }
        val maxLessonDate = activeLessons.maxOfOrNull { it.date }
        val absencesInLessonSpan = if (minLessonDate != null && maxLessonDate != null) {
            grades.count {
                it.isAbsence &&
                    !it.date.isBefore(minLessonDate) &&
                    !it.date.isAfter(maxLessonDate)
            }
        } else {
            0
        }
        val attendancePercent = if (totalLessons > 0) {
            ((totalLessons - absencesInLessonSpan).coerceAtLeast(0)) * 100.0 / totalLessons
        } else {
            null
        }

        // Стрик оценок >= 4 (хорошие и отличные подряд)
        var currentStreak = 0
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
        currentStreak = running

        val totalWeightSum = numericSorted.sumOf { it.weight.takeIf { w -> w.isFinite() && w > 0.0 } ?: 1.0 }

        // По предметам
        val finalBySubjectId = finalGrades.associateBy { it.subjectId }
        val finalByName = finalGrades.associateBy { it.subjectName.lowercase(RU_LOCALE) }

        val subjectStats = grades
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

        val withAverage = subjectStats.filter { it.average != null }
        val bestSubjects = withAverage
            .sortedWith(compareByDescending<SubjectAnalytics> { it.average }.thenByDescending { it.gradesCount })
            .take(5)
        val focusSubjects = withAverage
            .sortedWith(compareBy<SubjectAnalytics> { it.average }.thenByDescending { it.twosCount })
            .take(5)
        val borderlineSubjects = withAverage
            .filter { it.borderStatus != BorderStatus.STABLE }
            .sortedBy { it.deltaToThreshold ?: Double.MAX_VALUE }
        val topAbsenceSubjects = subjectStats
            .filter { it.absencesCount > 0 }
            .sortedByDescending { it.absencesCount }
            .take(5)
        val topRemarkSubjects = subjectStats
            .filter { it.remarksCount > 0 }
            .sortedByDescending { it.remarksCount }
            .take(5)

        // По дням недели (Пн–Сб, плюс Вс если там есть данные)
        val baseDays = DayOfWeek.entries.filter { dow ->
            dow != DayOfWeek.SUNDAY ||
                activeLessons.any { it.date.dayOfWeek == dow } ||
                grades.any { it.date.dayOfWeek == dow }
        }
        val weekdayStats = baseDays.map { dow ->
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
        val busiestWeekday = weekdayStats
            .filter { it.lessonsCount > 0 }
            .maxByOrNull { it.lessonsCount }

        // По месяцам
        val monthStats = grades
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

        // По типам работ
        val workTypeStats = numericSorted
            .groupBy { (it.workType?.trim()).orEmpty().ifEmpty { "Без категории" } }
            .mapNotNull { (type, list) ->
                val avg = GradeCalculator.calculateAverage(list) ?: return@mapNotNull null
                WorkTypeAnalytics(workType = type, average = avg, count = list.size)
            }
            .sortedByDescending { it.count }
            .take(6)

        // Сводка по итоговым оценкам
        val finalSummary = if (finalGrades.isNotEmpty()) {
            var c5 = 0
            var c4 = 0
            var c3 = 0
            var c2 = 0
            var matching = 0
            var higher = 0
            var lower = 0
            val statsById = subjectStats.associateBy { it.subjectId }
            val statsByName = subjectStats.associateBy { it.subjectName.lowercase(RU_LOCALE) }
            for (fg in finalGrades) {
                val v = fg.value ?: continue
                when (v) {
                    5 -> c5++
                    4 -> c4++
                    3 -> c3++
                    2 -> c2++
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
            FinalGradesSummary(
                distribution = GradeDistribution(c5, c4, c3, c2),
                matchingProjected = matching,
                higherThanProjected = higher,
                lowerThanProjected = lower,
            )
        } else {
            null
        }

        // Домашние задания (исключаем пустые заглушки вроде «не задано» / «нет»)
        val meaningfulHomeworks = homeworks.filter { it.isMeaningful }
        val totalHw = meaningfulHomeworks.size
        val doneHw = meaningfulHomeworks.count { it.isCompleted }
        val personalHw = meaningfulHomeworks.count { it.isPersonal }
        val hwPercent = if (totalHw > 0) doneHw * 100.0 / totalHw else null
        val topHwSubjects = meaningfulHomeworks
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

        // Самый урожайный день на пятёрки
        val bestFiveDay = numericSorted
            .filter { it.value == 5 }
            .groupBy { it.date }
            .maxByOrNull { it.value.size }

        // Сравнение с предыдущим периодом
        val prevAvg = if (previousPeriodGrades.isNotEmpty()) {
            GradeCalculator.calculateAverage(previousPeriodGrades)
        } else {
            null
        }
        val deltaVsPrev = if (overallSummary.average != null && prevAvg != null) {
            overallSummary.average - prevAvg
        } else {
            null
        }

        // Тепловая карта активности по дням
        val dailyActivity = grades
            .groupBy { it.date }
            .toSortedMap()
            .map { (date, list) ->
                DailyActivityPoint(
                    date = date,
                    gradesCount = list.count { it.isNumeric },
                    absencesCount = list.count { it.isUnexcusedAbsence },
                    remarksCount = list.count { it.isRemark },
                )
            }

        // Простое (невзвешенное) среднее для сравнения с учётом коэффициентов
        val unweightedAverage = if (numericSorted.isNotEmpty()) {
            numericSorted.mapNotNull { it.value }.average()
        } else {
            null
        }

        // Рычаги роста: где быстрее всего поднять прогнозную оценку на +1 пятёрками
        val upgradeLevers = grades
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

        // Серии динамики по отдельным предметам (для сравнения на одном графике)
        val subjectTrends = grades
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

        // Корреляция: следующая оценка после пропуска по тому же предмету vs без пропуска
        val afterAbsValues = mutableListOf<Int>()
        val noAbsValues = mutableListOf<Int>()
        grades.groupBy { it.subjectId }.values.forEach { subjGrades ->
            val chronological = subjGrades.sortedWith(compareBy<Grade> { it.date }.thenBy { it.id })
            var sawAbsence = false
            for (g in chronological) {
                if (g.isUnexcusedAbsence) {
                    sawAbsence = true
                } else if (g.isNumeric) {
                    val v = g.value ?: continue
                    if (sawAbsence) {
                        afterAbsValues += v
                        sawAbsence = false
                    } else {
                        noAbsValues += v
                    }
                }
            }
        }
        val attendanceCorrelation = if (afterAbsValues.size >= 2 && noAbsValues.size >= 2) {
            AttendanceCorrelation(
                avgAfterAbsence = afterAbsValues.average(),
                countAfterAbsence = afterAbsValues.size,
                avgWithoutAbsence = noAbsValues.average(),
                countWithoutAbsence = noAbsValues.size,
            )
        } else {
            null
        }

        return AnalyticsReport(
            overallAverage = overallSummary.average,
            weightedQualityPercent = qualityPercent,
            successPercent = successPercent,
            attendancePercent = attendancePercent,
            totalNumericGrades = totalNumeric,
            totalLessons = totalLessons,
            avgLessonsPerDay = avgLessonsPerDay,
            busiestWeekday = busiestWeekday,
            distribution = dist,
            absencesCount = absences,
            excusedAbsencesCount = excusedAbsences,
            latesCount = lates,
            remarksCount = remarks,
            currentGoodStreak = currentStreak,
            bestGoodStreak = bestStreak,
            runningAverages = GradeCalculator.runningAverages(numericSorted),
            dailyActivity = dailyActivity,
            unweightedAverage = unweightedAverage,
            upgradeLevers = upgradeLevers,
            subjectTrends = subjectTrends,
            attendanceCorrelation = attendanceCorrelation,
            bestSubjects = bestSubjects,
            focusSubjects = focusSubjects,
            borderlineSubjects = borderlineSubjects,
            topAbsenceSubjects = topAbsenceSubjects,
            topRemarkSubjects = topRemarkSubjects,
            weekdays = weekdayStats,
            months = monthStats,
            workTypes = workTypeStats,
            finalSummary = finalSummary,
            totalHomework = totalHw,
            completedHomework = doneHw,
            personalHomeworkCount = personalHw,
            homeworkCompletionPercent = hwPercent,
            topHomeworkSubjects = topHwSubjects,
            totalTeachers = teachersCount,
            previousPeriodLabel = previousPeriodLabel,
            previousPeriodAverage = prevAvg,
            averageDeltaVsPrevious = deltaVsPrev,
            periodBestDayLabel = bestFiveDay?.key?.let {
                "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.FULL, RU_LOCALE)}"
            },
            periodBestDayCount = bestFiveDay?.value?.size ?: 0,
            totalWeightSum = totalWeightSum,
        )
    }
}
