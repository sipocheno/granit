package ru.granit.diary.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository

/**
 * Вечерний дайджест: сколько уроков завтра и сколько заданий ещё не выполнено.
 */
class EveningDigestWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.eveningDigestEnabled) return Result.success()

        val session = repository.getSession()
        val studentId = session?.selectedStudentId
        val quiet = QuietHoursChecker.isQuietTime(
            AppClock.nowTime.value, prefs.quietHoursEnabled, prefs.quietHoursStartMinutes, prefs.quietHoursEndMinutes,
        )
        if (studentId != null && !quiet && prefs.notificationsEnabled) {
            val today = AppClock.today.value
            val nextDay = DateFormatting.nextSchoolDay(today, if (prefs.showSunday) 7 else prefs.weekDays)
            val lessons = repository.getLessonsForDate(studentId, nextDay)
                .filter { !it.isCancelled }
            val hw = repository.getHomeworksForDate(studentId, nextDay)
            val undone = hw.count { !it.isCompleted }
            if (lessons.isNotEmpty() || undone > 0) {
                val label = if (nextDay == today.plusDays(1)) "На завтра" else "На ${DateFormatting.weekdayAndDate(nextDay)}"
                notificationHelper.showEveningDigestNotification(
                    lessonsCount = lessons.size,
                    undoneHomeworkCount = undone,
                    dayLabel = label,
                )
            }
        }

        // Перепланируем на следующий день
        EveningDigestScheduler.schedule(applicationContext, enabled = true, minutesOfDay = prefs.eveningDigestMinutes)
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "granit_evening_digest"
    }
}

object EveningDigestScheduler {

    fun schedule(context: Context, enabled: Boolean, minutesOfDay: Int) {
        val manager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            manager.cancelUniqueWork(EveningDigestWorker.UNIQUE_WORK_NAME)
            return
        }
        val safeMinutes = minutesOfDay.coerceIn(18 * 60, 21 * 60)
        val targetTime = LocalTime.of(safeMinutes / 60, safeMinutes % 60)
        val now = LocalDateTime.now()
        var nextRun = LocalDateTime.of(now.toLocalDate(), targetTime)
        if (!nextRun.isAfter(now)) {
            nextRun = nextRun.plusDays(1)
        }
        val delayMinutes = Duration.between(now, nextRun).toMinutes().coerceAtLeast(1L)

        val request = OneTimeWorkRequestBuilder<EveningDigestWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .build()

        manager.enqueueUniqueWork(
            EveningDigestWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
