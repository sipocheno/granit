package ru.granit.diary.widget

import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import ru.granit.diary.sync.LessonAlarmReceiver
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import ru.granit.diary.core.storage.prefs.WidgetInstanceConfig
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository

/**
 * 64-битный стабильный идентификатор элемента для Glance `LazyColumn` (FNV-1a),
 * исключающий коллизии 32-битного `String.hashCode()` при диффинге `RemoteViews`.
 */
internal fun stableWidgetItemId(key: String): Long {
    var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325UL
    for (ch in key) {
        hash = hash xor ch.code.toLong()
        hash *= 0x100000001b3L
    }
    return hash
}

data class NextLessonSnapshot(
    val title: String,
    val subtitle: String,
    val statusText: String,
    val isInProgress: Boolean,
    val subjectId: String? = null,
    val subjectName: String? = null,
)

data class DayScheduleSnapshot(
    val headerTitle: String,
    val lessons: List<Lesson>,
    val periodId: String? = null,
)

data class AverageGradesSnapshot(
    val averageText: String,
    val periodTitle: String,
    val recentGrades: List<Grade>,
    val periodId: String? = null,
)

data class HomeworkWidgetSnapshot(
    val headerTitle: String,
    val items: List<Homework>,
    val dayOffset: Int = 0,
    val targetDate: LocalDate = AppClock.today.value,
    val toggleLabel: String = "Завтра",
)

/**
 * Читает актуальные данные для виджетов напрямую из Room без сетевых запросов.
 */
object WidgetDataReader : KoinComponent {
    private val repository: DiaryRepository by inject()
    private val preferencesStore: UserPreferencesStore by inject()

    suspend fun loadGradePaletteConfig(context: Context): Pair<GradeColorScheme, Boolean> {
        val prefs = preferencesStore.getPreferences()
        val isDark = when (prefs.themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> {
                val night = context.resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK
                night == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
        }
        return prefs.gradeColorScheme to isDark
    }

    suspend fun loadInstanceConfig(context: Context, id: GlanceId): WidgetInstanceConfig {
        val prefs = preferencesStore.getPreferences()
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context).getAppWidgetId(id)
        }.getOrDefault(-1)
        return prefs.widgetConfigs[appWidgetId.toString()] ?: WidgetInstanceConfig()
    }

    suspend fun loadNextLesson(studentIdOverride: String? = null): NextLessonSnapshot {
        val studentId = repository.activeWidgetStudentId(studentIdOverride)
            ?: return NextLessonSnapshot(
                title = "Гранит",
                subtitle = "Войдите в дневник",
                statusText = "",
                isInProgress = false,
            )
        val prefs = preferencesStore.getPreferences()
        val today = AppClock.today.value
        val now = LocalTime.now()
        val todayLessons = repository.getLessonsForDate(studentId, today)
            .filter { !it.isCancelled }
            .sortedBy { it.number }

        val ongoing = todayLessons.firstOrNull { it.isOngoingAt(now) }
        if (ongoing != null) {
            val minsLeft = Duration.between(now, ongoing.endTime).toMinutes().toInt().coerceAtLeast(1)
            return NextLessonSnapshot(
                title = ongoing.subjectName,
                subtitle = ongoing.room?.let { "каб. $it" } ?: "${ongoing.number} урок",
                statusText = "Идёт · до конца ${RussianPlural.minutes(minsLeft)}",
                isInProgress = true,
                subjectId = ongoing.subjectId,
                subjectName = ongoing.subjectName,
            )
        }

        val upcoming = todayLessons.firstOrNull { it.startTime?.isAfter(now) == true }
        if (upcoming != null) {
            val minsUntil = Duration.between(now, upcoming.startTime).toMinutes().toInt().coerceAtLeast(1)
            return NextLessonSnapshot(
                title = upcoming.subjectName,
                subtitle = upcoming.room?.let { "каб. $it" } ?: "${upcoming.number} урок",
                statusText = if (minsUntil < 60) {
                    "Через ${RussianPlural.minutes(minsUntil)}"
                } else {
                    "В ${DateFormatting.formatTime(upcoming.startTime)}"
                },
                isInProgress = false,
                subjectId = upcoming.subjectId,
                subjectName = upcoming.subjectName,
            )
        }

        if (todayLessons.any { it.endTime == null }) {
            return NextLessonSnapshot(
                title = DateFormatting.weekdayAndDate(today),
                subtitle = "",
                statusText = "",
                isInProgress = false,
            )
        }
        val nextDay = DateFormatting.nextSchoolDay(today, if (prefs.showSunday) 7 else prefs.weekDays)
        val nextLessons = repository.getLessonsForDate(studentId, nextDay)
            .filter { !it.isCancelled }
            .sortedBy { it.number }
        val firstTomorrow = nextLessons.firstOrNull()
        return if (firstTomorrow != null) {
            NextLessonSnapshot(
                title = firstTomorrow.subjectName,
                subtitle = firstTomorrow.room?.let { "каб. $it" } ?: "${firstTomorrow.number} урок",
                statusText = "${DateFormatting.weekdayAndDate(nextDay)} · ${DateFormatting.formatTime(firstTomorrow.startTime)}",
                isInProgress = false,
            )
        } else {
            NextLessonSnapshot(
                title = "Уроков нет",
                subtitle = "Откройте дневник",
                statusText = DateFormatting.weekdayAndDate(nextDay),
                isInProgress = false,
            )
        }
    }

    suspend fun loadDaySchedule(studentIdOverride: String? = null): DayScheduleSnapshot {
        val studentId = repository.activeWidgetStudentId(studentIdOverride)
            ?: return DayScheduleSnapshot(
                headerTitle = "Дневник «Гранит»",
                lessons = emptyList(),
            )
        val prefs = preferencesStore.getPreferences()
        val today = AppClock.today.value
        val now = LocalTime.now()
        val todayLessons = repository.getLessonsForDate(studentId, today)
            .filter { !it.isCancelled }
            .sortedBy { it.number }
        val lastEnd = todayLessons.mapNotNull { it.endTime }.maxOrNull()
        val currentPeriodId = repository.observeAcademicPeriods(studentId).firstOrNull()
            ?.firstOrNull { it.isCurrent }?.id

        val shouldShowTomorrow = todayLessons.isEmpty() || (todayLessons.all { it.endTime != null } && lastEnd != null && now.isAfter(lastEnd))
        return if (shouldShowTomorrow) {
            val nextDay = DateFormatting.nextSchoolDay(today, if (prefs.showSunday) 7 else prefs.weekDays)
            val nextLessons = repository.getLessonsForDate(studentId, nextDay).filterNot { it.isCancelled }.sortedBy { it.number }
            DayScheduleSnapshot(
                headerTitle = if (nextDay == today.plusDays(1)) {
                    "Завтра · ${DateFormatting.weekdayAndDate(nextDay)}"
                } else {
                    DateFormatting.weekdayAndDate(nextDay)
                },
                lessons = nextLessons,
                periodId = currentPeriodId,
            )
        } else {
            DayScheduleSnapshot(
                headerTitle = "Сегодня · ${DateFormatting.weekdayAndDate(today)}",
                lessons = todayLessons,
                periodId = currentPeriodId,
            )
        }
    }
    suspend fun computeCurrentLessonProgressPercent(): Int? {
        val studentId = repository.activeWidgetStudentId() ?: return null
        val today = AppClock.today.value
        val now = LocalTime.now()
        val lessons = repository.getLessonsForDate(studentId, today).filterNot { it.isCancelled }.sortedBy { it.number }
        val ongoing = lessons.firstOrNull { it.isOngoingAt(now) }
            ?: return null
        val totalSeconds = Duration.between(ongoing.startTime, ongoing.endTime).seconds.coerceAtLeast(1L)
        val elapsedSeconds = Duration.between(ongoing.startTime, now).seconds.coerceIn(0L, totalSeconds)
        return ((elapsedSeconds * 100L) / totalSeconds).toInt().coerceIn(0, 100)
    }

    suspend fun loadTomorrowHomework(
        studentIdOverride: String? = null,
        hideCompletedOverride: Boolean = false,
        dayOffset: Int = 0,
    ): HomeworkWidgetSnapshot {
        val studentId = repository.activeWidgetStudentId(studentIdOverride)
            ?: return HomeworkWidgetSnapshot(headerTitle = "Домашка", items = emptyList())
        val prefs = preferencesStore.getPreferences()
        val today = AppClock.today.value
        val now = LocalTime.now()
        val todayLessons = repository.getLessonsForDate(studentId, today)
        val activeToday = todayLessons.filter { !it.isCancelled }
        val lastEnd = activeToday.mapNotNull { it.endTime }.maxOrNull()
        val dayFinished = activeToday.isEmpty() ||
            (activeToday.all { it.endTime != null } && lastEnd != null && !now.isBefore(lastEnd))
        val baseDate = if (!dayFinished) {
            today
        } else {
            DateFormatting.nextSchoolDay(today, if (prefs.showSunday) 7 else prefs.weekDays)
        }
        val safeOffset = dayOffset.coerceIn(0, 1)
        val targetDate = if (safeOffset == 0) {
            baseDate
        } else {
            DateFormatting.nextSchoolDay(baseDate, if (prefs.showSunday) 7 else prefs.weekDays)
        }
        val rawItems = repository.getHomeworksForDate(studentId, targetDate)
        val filtered = if (prefs.widgetShowOnlyUndoneHomework || hideCompletedOverride) {
            rawItems.filter { !it.isCompleted }
        } else {
            rawItems
        }
        val items = filtered.sortedWith(compareBy<Homework> { it.isCompleted }.thenBy { it.subjectName })
        val header = DateFormatting.homeworkSectionHeader(targetDate, today)
        val toggleLabel = if (safeOffset == 0) {
            val next = DateFormatting.nextSchoolDay(baseDate, if (prefs.showSunday) 7 else prefs.weekDays)
            if (next == today.plusDays(1)) "Завтра ›" else "${DateFormatting.shortWeekday(next)} ›"
        } else {
            "‹ ${if (baseDate == today) "Сегодня" else DateFormatting.shortWeekday(baseDate)}"
        }
        return HomeworkWidgetSnapshot(
            headerTitle = header,
            items = items,
            dayOffset = safeOffset,
            targetDate = targetDate,
            toggleLabel = toggleLabel,
        )
    }

    suspend fun loadAverageGrades(
        studentIdOverride: String? = null,
        mode: String = WidgetInstanceConfig.MODE_GRADES_RECENT,
    ): AverageGradesSnapshot {
        val studentId = repository.activeWidgetStudentId(studentIdOverride)
            ?: return AverageGradesSnapshot(averageText = "—", periodTitle = "Гранит", recentGrades = emptyList())
        val periods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
        val current = periods.firstOrNull { it.isCurrent } ?: periods.firstOrNull()
        val grades = if (current != null) {
            repository.observeGradesInRange(studentId, current.startDate, current.endDate).firstOrNull().orEmpty()
        } else {
            emptyList()
        }
        val avg = GradeCalculator.calculateAverage(grades)
        val filtered = when (mode) {
            WidgetInstanceConfig.MODE_GRADES_PROBLEMS -> grades.filter {
                (it.isNumeric && (it.value ?: 5) <= 3) || it.isRemark || it.isUnexcusedAbsence || it.isLate
            }
            else -> grades.filter { it.isNumeric || it.isRemark || it.isAbsence || it.isLate || it.isSpecialMark }
        }
        val recent = filtered
            .sortedWith(compareByDescending<Grade> { it.date }.thenByDescending { it.id })
            .take(10)
        val header = when (mode) {
            WidgetInstanceConfig.MODE_GRADES_PROBLEMS -> "Внимание"
            WidgetInstanceConfig.MODE_GRADES_AVERAGE -> current?.title ?: "Средний балл"
            else -> "Последние"
        }
        return AverageGradesSnapshot(
            averageText = avg?.let(DateFormatting::formatAverage) ?: "—",
            periodTitle = header,
            recentGrades = recent,
            periodId = current?.id,
        )
    }

    suspend fun refreshDynamicShortcuts(context: Context) {
        ru.granit.diary.shortcut.DynamicShortcutsUpdater.refresh(context, repository)
    }
}

abstract class LessonWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.sendBroadcast(Intent(context, LessonAlarmReceiver::class.java))
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.sendBroadcast(Intent(context, LessonAlarmReceiver::class.java))
    }
}

internal suspend fun DiaryRepository.activeWidgetStudentId(overrideId: String? = null): String? {
    val selected = getSession()?.selectedStudentId?.takeIf { it.isNotBlank() } ?: return null
    val students = observeStudents().firstOrNull().orEmpty()
    if (students.none { it.id == selected }) return null
    return (overrideId ?: selected).takeIf { id -> students.any { it.id == id } }
}

object WidgetUpdater {
    private suspend inline fun safeRefresh(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun refreshAll(context: Context) {
        safeRefresh { NextLessonWidget().updateAll(context) }
        safeRefresh { LessonCountdownWidget().updateAll(context) }
        safeRefresh { DayScheduleWidget().updateAll(context) }
        safeRefresh { AverageGradesWidget().updateAll(context) }
        safeRefresh { HomeworkWidget().updateAll(context) }
        safeRefresh { WidgetDataReader.refreshDynamicShortcuts(context) }
        safeRefresh {
            android.service.quicksettings.TileService.requestListeningState(
                context,
                android.content.ComponentName(context, ru.granit.diary.tile.NextLessonTileService::class.java),
            )
        }
    }
}
