package ru.granit.diary.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.firstOrNull
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.storage.prefs.AppStateStore
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.widget.WidgetDataReader
import ru.granit.diary.widget.WidgetUpdater

class GradesSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
    private val appStateStore: AppStateStore,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val session = repository.getSession() ?: return Result.success()
        val studentId = session.selectedStudentId ?: return Result.success()
        val prefs = preferencesStore.getPreferences()

        if (session.isDemoMode) {
            WidgetUpdater.refreshAll(applicationContext)
            LessonAlarmScheduler.scheduleNext(applicationContext)
            return Result.success()
        }

        val today = AppClock.today.value
        val nowTime = AppClock.nowTime.value
        val allStudents = repository.observeStudents().firstOrNull().orEmpty()
        val studentLabel = if (allStudents.size > 1) {
            allStudents.firstOrNull { it.id == studentId }
                ?.shortName
                ?.substringBefore(" ")
                ?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val inLessonNow = if (prefs.quietDuringLessonsEnabled) {
            repository.getLessonsForDate(studentId, today).any { lesson ->
                !lesson.isCancelled && !nowTime.isBefore(lesson.startTime) && nowTime.isBefore(lesson.endTime)
            }
        } else {
            false
        }
        val quiet = inLessonNow || QuietHoursChecker.isQuietTime(
            now = nowTime,
            enabled = prefs.quietHoursEnabled,
            startMinutes = prefs.quietHoursStartMinutes,
            endMinutes = prefs.quietHoursEndMinutes,
        )

        val monday = DateFormatting.mondayOf(today)
        val weekResult = repository.syncWeek(
            studentId = studentId,
            weekStart = monday,
            force = true,
            detectChanges = prefs.notificationsEnabled && prefs.notifyScheduleChanges,
        )
        if (!quiet && prefs.notificationsEnabled && prefs.notifyScheduleChanges && weekResult.changes.isNotEmpty()) {
            notificationHelper.showScheduleChangesNotification(weekResult.changes, studentLabel = studentLabel)
        }

        // Предзагрузка соседних недель по Wi-Fi, чтобы перелистывание в «Дневнике» было мгновенным
        if (isUnmeteredWifi(applicationContext)) {
            val nextWeek = repository.syncWeek(
                studentId = studentId,
                weekStart = monday.plusWeeks(1),
                force = false,
                detectChanges = prefs.notificationsEnabled && prefs.notifyScheduleChanges,
            )
            if (!quiet && nextWeek.changes.isNotEmpty()) {
                notificationHelper.showScheduleChangesNotification(nextWeek.changes, studentLabel = studentLabel)
            }
            repository.syncWeek(studentId = studentId, weekStart = monday.minusWeeks(1), force = false)
        }

        var transientError = weekResult.error is DiaryError.NetworkUnavailable ||
            weekResult.error is DiaryError.PortalMaintenance

        val periods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
        val currentPeriod = periods.firstOrNull { it.isCurrent } ?: periods.firstOrNull()
        if (currentPeriod != null) {
            val gradesResult = repository.syncGrades(
                studentId = studentId,
                period = currentPeriod,
                detectNewGrades = prefs.notificationsEnabled && (prefs.notifyNewGrades || prefs.notifyRemarks),
                force = true,
            )
            if (gradesResult.error is DiaryError.NetworkUnavailable || gradesResult.error is DiaryError.PortalMaintenance) {
                transientError = true
            }
            if (!quiet && prefs.notificationsEnabled) {
                val filteredGrades = gradesResult.newGrades.filter { grade ->
                    val maxGrade = prefs.subjectGradeMaxOverrides[grade.subjectId] ?: prefs.notifyGradeMaxValue
                    maxGrade == null || (grade.value ?: 5) <= maxGrade
                }
                if (prefs.notifyNewGrades && filteredGrades.isNotEmpty()) {
                    notificationHelper.showNewGradesNotification(
                        grades = filteredGrades,
                        prioritySubjects = prefs.prioritySubjects,
                        subjectSounds = prefs.subjectNotificationSounds,
                        studentLabel = studentLabel,
                    )
                }
                if (prefs.notifyRemarks && gradesResult.newRemarks.isNotEmpty()) {
                    notificationHelper.showRemarksNotification(gradesResult.newRemarks, studentLabel = studentLabel)
                }
            }
        }

        val hwResult = repository.syncHomework(
            studentId = studentId,
            from = today,
            to = today.plusDays(14),
            force = true,
            detectNew = prefs.notificationsEnabled && prefs.notifyNewHomework,
        )
        if (hwResult.error is DiaryError.NetworkUnavailable || hwResult.error is DiaryError.PortalMaintenance) {
            transientError = true
        }
        if (!quiet && prefs.notificationsEnabled && prefs.notifyNewHomework && hwResult.newHomeworks.isNotEmpty()) {
            notificationHelper.showNewHomeworkNotification(hwResult.newHomeworks, studentLabel = studentLabel)
        }

        // Умный утренний брифинг за N минут до первого урока (один раз в день)
        if (prefs.notificationsEnabled && prefs.morningBriefingEnabled && !quiet) {
            maybeSendMorningBriefing(studentId, today, prefs.morningBriefingMinutesBefore, studentLabel)
        }

        if (prefs.liveLessonTimerEnabled && prefs.notificationsEnabled) {
            val snap = WidgetDataReader.loadNextLesson()
            val progress = WidgetDataReader.computeCurrentLessonProgressPercent()
            if (snap.isInProgress || progress != null) {
                notificationHelper.updateLessonTimerNotification(
                    snapshot = snap,
                    progressPercent = progress,
                    accentColorArgb = prefs.lessonTimerAccentArgb,
                )
            } else {
                notificationHelper.cancelLessonTimerNotification()
            }
        } else {
            notificationHelper.cancelLessonTimerNotification()
        }

        WidgetUpdater.refreshAll(applicationContext)
        LessonAlarmScheduler.scheduleNext(applicationContext)

        if (transientError && runAttemptCount < MAX_RETRY_ATTEMPTS) {
            return Result.retry()
        }
        return Result.success()
    }

    private suspend fun maybeSendMorningBriefing(
        studentId: String,
        today: LocalDate,
        minutesBefore: Int,
        studentLabel: String?,
    ) {
        val lastSentDay = appStateStore.getLastBriefingEpochDay(studentId)
        if (lastSentDay == today.toEpochDay()) return

        val lessons = repository.getLessonsForDate(studentId, today)
            .filter { !it.isCancelled }
            .sortedBy { it.number }
        val first = lessons.firstOrNull() ?: return
        val now = AppClock.nowTime.value
        val minsToFirst = Duration.between(now, first.startTime).toMinutes()
        if (minsToFirst in 10..minutesBefore.toLong()) {
            val notesMap = repository.observeLessonNotes().firstOrNull().orEmpty()
            val noteHints = lessons.mapNotNull { l ->
                notesMap[l.id]?.takeIf { it.isNotBlank() }?.let { "${l.subjectName}: $it" }
            }.take(2).joinToString("; ")
            val firstDesc = "${first.subjectName} в ${DateFormatting.formatTime(first.startTime)}" +
                (first.room?.let { " (каб. $it)" } ?: "")
            notificationHelper.showMorningBriefingNotification(
                lessonsCount = lessons.size,
                firstLessonSummary = firstDesc,
                remindersText = noteHints.takeIf { it.isNotBlank() },
                studentLabel = studentLabel,
            )
            appStateStore.setLastBriefingEpochDay(studentId, today.toEpochDay())
        }
    }

    private fun isUnmeteredWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "granit_grades_periodic_sync"
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}

object SyncScheduler {

    fun schedule(
        context: Context,
        enabled: Boolean,
        intervalMinutes: Int,
    ) {
        val manager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            manager.cancelUniqueWork(GradesSyncWorker.UNIQUE_WORK_NAME)
            return
        }

        val safeMinutes = intervalMinutes.coerceIn(15, 360).toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<GradesSyncWorker>(safeMinutes, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .build()

        manager.enqueueUniquePeriodicWork(
            GradesSyncWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}
