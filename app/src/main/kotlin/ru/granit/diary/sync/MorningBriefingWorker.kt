package ru.granit.diary.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.firstOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import ru.granit.diary.core.storage.prefs.AppStateStore
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository

class MorningBriefingWorker(
    context: Context,
    params: WorkerParameters,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
    private val appStateStore: AppStateStore,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val session = repository.getSession() ?: return Result.success()
        val studentId = session.selectedStudentId ?: return Result.success()
        val prefs = preferencesStore.getPreferences()
        if (!prefs.notificationsEnabled || !prefs.morningBriefingEnabled || session.isDemoMode) return Result.success()
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val lessons = repository.getLessonsForDate(studentId, today).filterNot { it.isCancelled }.sortedBy { it.number }
        val first = lessons.firstOrNull()
        val start = first?.startTime
        val quiet = QuietHoursChecker.isQuietNow(repository, prefs, studentId, now)
        if (first != null && start != null && !quiet &&
            now < today.atTime(start) && now >= today.atTime(start).minusMinutes(prefs.morningBriefingMinutesBefore.toLong()) &&
            appStateStore.getLastBriefingEpochDay(studentId) != today.toEpochDay()
        ) {
            val notes = repository.observeLessonNotes().firstOrNull().orEmpty()
            val hints = lessons.mapNotNull { lesson ->
                notes[lesson.id]?.takeIf { it.isNotBlank() }?.let { "${lesson.subjectName}: $it" }
            }.take(2).joinToString("; ")
            val room = first.room?.let { " (каб. $it)" }.orEmpty()
            val summary = "${first.subjectName} в ${DateFormatting.formatTime(start)}$room"
            if (repository.getSession()?.selectedStudentId == studentId &&
                notificationHelper.showMorningBriefingNotification(lessons.size, summary, hints.ifBlank { null })
            ) {
                appStateStore.setLastBriefingEpochDay(studentId, today.toEpochDay())
            }
        }
        val early = start != null && now < today.atTime(start).minusMinutes(prefs.morningBriefingMinutesBefore.toLong())
        MorningBriefingScheduler.schedule(
            applicationContext,
            nextDay = !early && (!quiet || start == null || now.toLocalTime() >= start),
            fromWorker = true,
        )
        return Result.success()
    }
}

object MorningBriefingScheduler : KoinComponent {
    private val repository: DiaryRepository by inject()
    private val preferencesStore: UserPreferencesStore by inject()
    private val appStateStore: AppStateStore by inject()

    suspend fun schedule(context: Context, nextDay: Boolean = false, fromWorker: Boolean = false) {
        val manager = WorkManager.getInstance(context)
        val prefs = preferencesStore.getPreferences()
        val session = repository.getSession()
        val studentId = session?.selectedStudentId
        if (!prefs.notificationsEnabled || !prefs.morningBriefingEnabled || studentId == null || session.isDemoMode) {
            manager.cancelUniqueWork(NAME)
            manager.cancelAllWorkByTag(NAME)
            appStateStore.setLastBriefingRunAtMillis(-1L)
            return
        }
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val start = repository.getLessonsForDate(studentId, today)
            .filterNot { it.isCancelled }.minByOrNull { it.number }?.startTime
        val target = if (!nextDay && start != null && now.toLocalTime() < start &&
            appStateStore.getLastBriefingEpochDay(studentId) != today.toEpochDay()
        ) {
            today.atTime(start).minusMinutes(prefs.morningBriefingMinutesBefore.toLong())
        } else {
            today.plusDays(1).atStartOfDay()
        }
        val runAt = if (fromWorker && target <= now) {
            val end = today.atStartOfDay().plusMinutes(prefs.quietHoursEndMinutes.toLong())
            if (end > now && start != null && end.toLocalTime() < start) end else today.plusDays(1).atStartOfDay()
        } else target
        val runAtMillis = runAt.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (!fromWorker && appStateStore.getLastBriefingRunAtMillis() == runAtMillis) {
            return
        }
        val delayMillis = Duration.between(now, runAt).toMillis()
        val request = OneTimeWorkRequestBuilder<MorningBriefingWorker>()
            .addTag(NAME)
            .setInitialDelay(delayMillis.coerceAtLeast(if (fromWorker) 60_000L else 0L), TimeUnit.MILLISECONDS)
            .build()
        val policy = if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE
        manager.enqueueUniqueWork(NAME, policy, request)
        appStateStore.setLastBriefingRunAtMillis(runAtMillis)
    }

    private const val NAME = "granit_morning_briefing"
}
