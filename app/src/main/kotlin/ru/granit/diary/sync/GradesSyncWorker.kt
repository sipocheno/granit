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
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.firstOrNull
import ru.granit.diary.core.model.contract.DiaryError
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
    private val appStateStore: ru.granit.diary.core.storage.prefs.AppStateStore,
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
        val allStudents = repository.observeStudents().firstOrNull().orEmpty()
        val studentLabel = if (allStudents.size > 1) {
            allStudents.firstOrNull { it.id == studentId }
                ?.shortName
                ?.substringBefore(" ")
                ?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val monday = DateFormatting.mondayOf(today)
        val weekResult = repository.syncWeek(
            studentId = studentId,
            weekStart = monday,
            force = true,
            detectChanges = prefs.notificationsEnabled && prefs.notifyScheduleChanges,
            queueNotifications = true,
        )
        // Предзагрузка соседних недель по Wi-Fi, чтобы перелистывание в «Дневнике» было мгновенным
        if (isUnmeteredWifi(applicationContext)) {
            repository.syncWeek(
                studentId = studentId,
                weekStart = monday.plusWeeks(1),
                force = false,
                detectChanges = prefs.notificationsEnabled && prefs.notifyScheduleChanges,
                queueNotifications = true,
            )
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
                queueNotifications = true,
            )
            if (gradesResult.error is DiaryError.NetworkUnavailable || gradesResult.error is DiaryError.PortalMaintenance) {
                transientError = true
            }
        }

        val hwResult = repository.syncHomework(
            studentId = studentId,
            from = today,
            to = today.plusDays(14),
            force = true,
            detectNew = prefs.notificationsEnabled && prefs.notifyNewHomework,
            queueNotifications = true,
        )
        if (hwResult.error is DiaryError.NetworkUnavailable || hwResult.error is DiaryError.PortalMaintenance) {
            transientError = true
        }
        deliverPending(studentId, studentLabel)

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

    private suspend fun deliverPending(studentId: String, label: String?) {
        val ids = appStateStore.pendingNotifications(studentId)
        if (ids.isEmpty() || repository.getSession()?.selectedStudentId != studentId) return
        val prefs = preferencesStore.getPreferences()
        val now = java.time.LocalDateTime.now()
        val quiet = QuietHoursChecker.isQuietNow(repository, prefs, studentId, now)
        if (quiet || !prefs.notificationsEnabled || !notificationHelper.canPostNotifications()) return

        if (prefs.notifyScheduleChanges && ids.any { it.startsWith("schedule:") }) {
            val changes = repository.observeScheduleChanges(studentId).firstOrNull().orEmpty()
                .filter { !it.isRead && "schedule:${it.id}" in ids }
            notificationHelper.showScheduleChangesNotification(changes, label)
        }
        if (ids.any { it.startsWith("grade:") || it.startsWith("remark:") }) {
            val gradeIds = ids.mapNotNull { id ->
                when {
                    id.startsWith("grade:") -> id.removePrefix("grade:")
                    id.startsWith("remark:") -> id.removePrefix("remark:")
                    else -> null
                }
            }.toSet()
            val grades = repository.getGradesByIds(studentId, gradeIds)
            if (prefs.notifyNewGrades) {
                val filtered = grades.filter { grade ->
                    val maxGrade = prefs.subjectGradeMaxOverrides[grade.subjectId] ?: prefs.notifyGradeMaxValue
                    "grade:${grade.id}" in ids && (maxGrade == null || (grade.value ?: 5) <= maxGrade)
                }
                notificationHelper.showNewGradesNotification(studentId, filtered, prefs.prioritySubjects, prefs.subjectNotificationSounds, label)
            }
            if (prefs.notifyRemarks) {
                notificationHelper.showRemarksNotification(studentId, grades.filter { "remark:${it.id}" in ids }, label)
            }
        }
        if (prefs.notifyNewHomework && ids.any { it.startsWith("homework:") }) {
            val tasks = repository.observeAllHomework(studentId).firstOrNull().orEmpty()
                .filter { "homework:${it.id}" in ids && !it.isCompleted && !it.isPersonal }
            notificationHelper.showNewHomeworkNotification(tasks, label)
        }
        appStateStore.clearPendingNotifications(studentId, ids)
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
