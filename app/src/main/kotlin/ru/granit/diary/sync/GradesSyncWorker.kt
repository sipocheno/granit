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
        if (session.isDemoMode) {
            // В демо-режиме просто обновляем виджеты из кэша без сетевых запросов
            WidgetUpdater.refreshAll(applicationContext)
            return Result.success()
        }

        val prefs = preferencesStore.getPreferences()
        val monday = DateFormatting.mondayOf(LocalDate.now())
        repository.syncWeek(studentId, monday)

        val periods = repository.observePeriods(studentId).firstOrNull().orEmpty()
        val currentPeriod = periods.firstOrNull { it.isCurrent } ?: periods.firstOrNull()
        if (currentPeriod != null) {
            val result = repository.syncGrades(
                studentId = studentId,
                period = currentPeriod,
                detectNewGrades = prefs.notificationsEnabled,
            )
            if (result.newGrades.isNotEmpty() && prefs.notificationsEnabled) {
                val quiet = QuietHoursChecker.isQuietTime(
                    now = LocalTime.now(),
                    enabled = prefs.quietHoursEnabled,
                    startMinutes = prefs.quietHoursStartMinutes,
                    endMinutes = prefs.quietHoursEndMinutes,
                )
                if (!quiet) {
                    notificationHelper.showNewGradesNotification(result.newGrades)
                }
            }
        }

        WidgetUpdater.refreshAll(applicationContext)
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
