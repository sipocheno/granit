package ru.granit.diary.core.model.calculator

import java.time.format.TextStyle
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson

/**
 * Чистый расчёт всевозможной учебной аналитики из локальных доменных моделей.
 */
object AnalyticsCalculator {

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
        val qualityPercent = if (totalNumeric > 0) (dist.count5 + dist.count4) * 100.0 / totalNumeric else null
        val successPercent = if (totalNumeric > 0) (totalNumeric - dist.count2 - dist.count1) * 100.0 / totalNumeric else null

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
                it.isAbsence && !it.date.isBefore(minLessonDate) && !it.date.isAfter(maxLessonDate)
            }
        } else {
            0
        }
        val attendancePercent = if (totalLessons > 0) {
            ((totalLessons - absencesInLessonSpan).coerceAtLeast(0)) * 100.0 / totalLessons
        } else {
            null
        }

        val (currentStreak, bestStreak) = AnalyticsDetailsCalculator.computeGoodStreaks(numericSorted)
        val totalWeightSum = numericSorted.sumOf { it.weight.takeIf { w -> w.isFinite() && w > 0.0 } ?: 1.0 }
        val subjectStats = AnalyticsDetailsCalculator.computeSubjectStats(grades, finalGrades, roundingThreshold, offset)
        val withAverage = subjectStats.filter { it.average != null }
        val weekdayStats = AnalyticsDetailsCalculator.computeWeekdays(grades, activeLessons)
        val (totalHw, doneHw, topHwSubjects) = AnalyticsDetailsCalculator.computeHomeworkLoad(homeworks)
        val personalHw = homeworks.count { it.isMeaningful && it.isPersonal }
        val bestFiveDay = numericSorted.filter { it.value == 5 }.groupBy { it.date }.maxByOrNull { it.value.size }
        val prevAvg = if (previousPeriodGrades.isNotEmpty()) GradeCalculator.calculateAverage(previousPeriodGrades) else null
        val deltaVsPrev = if (overallSummary.average != null && prevAvg != null) overallSummary.average - prevAvg else null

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

        return AnalyticsReport(
            overallAverage = overallSummary.average,
            weightedQualityPercent = qualityPercent,
            successPercent = successPercent,
            attendancePercent = attendancePercent,
            totalNumericGrades = totalNumeric,
            totalLessons = totalLessons,
            avgLessonsPerDay = avgLessonsPerDay,
            busiestWeekday = weekdayStats.filter { it.lessonsCount > 0 }.maxByOrNull { it.lessonsCount },
            distribution = dist,
            absencesCount = absences,
            excusedAbsencesCount = excusedAbsences,
            latesCount = lates,
            remarksCount = remarks,
            currentGoodStreak = currentStreak,
            bestGoodStreak = bestStreak,
            runningAverages = GradeCalculator.runningAverages(numericSorted),
            dailyActivity = dailyActivity,
            unweightedAverage = if (numericSorted.isNotEmpty()) numericSorted.mapNotNull { it.value }.average() else null,
            upgradeLevers = AnalyticsDetailsCalculator.computeUpgradeLevers(grades, roundingThreshold),
            subjectTrends = AnalyticsDetailsCalculator.computeSubjectTrends(grades),
            attendanceCorrelation = AnalyticsDetailsCalculator.computeAttendanceCorrelation(grades),
            bestSubjects = withAverage.sortedWith(compareByDescending<SubjectAnalytics> { it.average }.thenByDescending { it.gradesCount }).take(5),
            focusSubjects = withAverage.sortedWith(compareBy<SubjectAnalytics> { it.average }.thenByDescending { it.twosCount }).take(5),
            borderlineSubjects = withAverage.filter { it.borderStatus != BorderStatus.STABLE }.sortedBy { it.deltaToThreshold ?: Double.MAX_VALUE },
            topAbsenceSubjects = subjectStats.filter { it.absencesCount > 0 }.sortedByDescending { it.absencesCount }.take(5),
            topRemarkSubjects = subjectStats.filter { it.remarksCount > 0 }.sortedByDescending { it.remarksCount }.take(5),
            weekdays = weekdayStats,
            months = AnalyticsDetailsCalculator.computeMonths(grades),
            workTypes = AnalyticsDetailsCalculator.computeWorkTypes(numericSorted),
            finalSummary = AnalyticsDetailsCalculator.computeFinalSummary(finalGrades, subjectStats),
            totalHomework = totalHw,
            completedHomework = doneHw,
            personalHomeworkCount = personalHw,
            homeworkCompletionPercent = if (totalHw > 0) doneHw * 100.0 / totalHw else null,
            topHomeworkSubjects = topHwSubjects,
            totalTeachers = teachersCount,
            previousPeriodLabel = previousPeriodLabel,
            previousPeriodAverage = prevAvg,
            averageDeltaVsPrevious = deltaVsPrev,
            periodBestDayLabel = bestFiveDay?.key?.let {
                "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.FULL, AnalyticsDetailsCalculator.RU_LOCALE)}"
            },
            periodBestDayCount = bestFiveDay?.value?.size ?: 0,
            totalWeightSum = totalWeightSum,
        )
    }
}
