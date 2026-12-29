package ru.granit.diary.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.firstOrNull
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.widget.WidgetDataReader
import ru.granit.diary.widget.WidgetUpdater

class GradesSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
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

        val quiet = QuietHoursChecker.isQuietTime(
            now = LocalTime.now(),
            enabled = prefs.quietHoursEnabled,
            startMinutes = prefs.quietHoursStartMinutes,
            endMinutes = prefs.quietHoursEndMinutes,
        )

        val monday = DateFormatting.mondayOf(LocalDate.now())
        val weekResult = repository.syncWeek(
            studentId = studentId,
            weekStart = monday,
            force = true,
            detectChanges = prefs.notificationsEnabled && prefs.notifyScheduleChanges,
        )
        if (!quiet && prefs.notificationsEnabled && prefs.notifyScheduleChanges && weekResult.changes.isNotEmpty()) {
            notificationHelper.showScheduleChangesNotification(weekResult.changes)
        }

        val periods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
        val currentPeriod = periods.firstOrNull { it.isCurrent } ?: periods.firstOrNull()
        if (currentPeriod != null) {
            val gradesResult = repository.syncGrades(
                studentId = studentId,
                period = currentPeriod,
                detectNewGrades = prefs.notificationsEnabled && (prefs.notifyNewGrades || prefs.notifyRemarks),
                force = true,
            )
            if (!quiet && prefs.notificationsEnabled) {
                val maxGrade = prefs.notifyGradeMaxValue
                val filteredGrades = if (maxGrade != null) {
                    gradesResult.newGrades.filter { (it.value ?: 5) <= maxGrade }
                } else {
                    gradesResult.newGrades
                }
                if (prefs.notifyNewGrades && filteredGrades.isNotEmpty()) {
                    notificationHelper.showNewGradesNotification(filteredGrades)
                }
                if (prefs.notifyRemarks && gradesResult.newRemarks.isNotEmpty()) {
                    notificationHelper.showRemarksNotification(gradesResult.newRemarks)
                }
            }
        }

        val hwResult = repository.syncHomework(
            studentId = studentId,
            from = LocalDate.now(),
            to = LocalDate.now().plusDays(14),
            force = true,
            detectNew = prefs.notificationsEnabled && prefs.notifyNewHomework,
        )
        if (!quiet && prefs.notificationsEnabled && prefs.notifyNewHomework && hwResult.newHomeworks.isNotEmpty()) {
            notificationHelper.showNewHomeworkNotification(hwResult.newHomeworks)
        }

        if (prefs.liveLessonTimerEnabled) {
            val snap = WidgetDataReader.loadNextLesson()
            val progress = WidgetDataReader.computeCurrentLessonProgressPercent()
            if (snap.isInProgress || progress != null) {
                notificationHelper.updateLessonTimerNotification(snap, progress)
            } else {
                notificationHelper.cancelLessonTimerNotification()
            }
        } else {
            notificationHelper.cancelLessonTimerNotification()
        }

        WidgetUpdater.refreshAll(applicationContext)
        LessonAlarmScheduler.scheduleNext(applicationContext)
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "granit_grades_periodic_sync"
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
            .build()

        manager.enqueueUniquePeriodicWork(
            GradesSyncWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}
