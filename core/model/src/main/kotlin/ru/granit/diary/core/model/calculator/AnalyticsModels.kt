package ru.granit.diary.core.model.calculator

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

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
