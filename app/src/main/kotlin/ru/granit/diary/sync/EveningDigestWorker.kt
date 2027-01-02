package ru.granit.diary.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import ru.granit.diary.core.storage.prefs.AppStateStore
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
    private val appStateStore: AppStateStore,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.eveningDigestEnabled) return Result.success()

        val session = repository.getSession()
        val studentId = session?.selectedStudentId
        val today = AppClock.today.value
        val todayEpochDay = today.toEpochDay()
        val alreadySentToday = studentId != null && appStateStore.getLastDigestEpochDay(studentId) == todayEpochDay
        var handledToday = alreadySentToday
        if (studentId != null && !alreadySentToday && prefs.notificationsEnabled &&
            !QuietHoursChecker.isQuietNow(repository, prefs, studentId, LocalDateTime.now())
        ) {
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
            appStateStore.setLastDigestEpochDay(studentId, todayEpochDay)
            handledToday = true
        }

        // Перепланируем на следующий день, если сегодняшний дайджест уже обработан
        EveningDigestScheduler.schedule(
            context = applicationContext,
            enabled = true,
            minutesOfDay = prefs.eveningDigestMinutes,
            forceNextDay = handledToday,
        )
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "granit_evening_digest"
    }
}

object EveningDigestScheduler {

    internal fun computeNextRun(
        now: LocalDateTime,
        minutesOfDay: Int,
        forceNextDay: Boolean = false,
    ): LocalDateTime {
        val safeMinutes = minutesOfDay.coerceIn(18 * 60, 21 * 60)
        val targetTime = LocalTime.of(safeMinutes / 60, safeMinutes % 60)
        var nextRun = LocalDateTime.of(now.toLocalDate(), targetTime)
        if (forceNextDay || !nextRun.isAfter(now)) {
            nextRun = nextRun.plusDays(1)
        }
        return nextRun
    }

    fun schedule(
        context: Context,
        enabled: Boolean,
        minutesOfDay: Int,
        forceNextDay: Boolean = false,
    ) {
        val manager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            manager.cancelUniqueWork(EveningDigestWorker.UNIQUE_WORK_NAME)
            return
        }
        val now = LocalDateTime.now()
        val nextRun = computeNextRun(now, minutesOfDay, forceNextDay)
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
