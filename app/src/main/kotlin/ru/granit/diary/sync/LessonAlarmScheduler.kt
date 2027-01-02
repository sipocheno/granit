package ru.granit.diary.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.widget.DayScheduleWidgetReceiver
import ru.granit.diary.widget.LessonCountdownWidgetReceiver
import ru.granit.diary.widget.NextLessonWidgetReceiver
import ru.granit.diary.widget.WidgetDataReader
import ru.granit.diary.widget.WidgetUpdater

/**
 * Обновляет виджеты и Live Update таймер урока точно по расписанию звонков (AlarmManager),
 * а не только раз в 30 минут через Glance/WorkManager.
 */
object LessonAlarmScheduler : KoinComponent {
    private val repository: DiaryRepository by inject()
    private val preferencesStore: UserPreferencesStore by inject()

    private const val REQUEST_CODE = 5101

    suspend fun scheduleNext(context: Context) {
        MorningBriefingScheduler.schedule(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, LessonAlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prefs = preferencesStore.getPreferences()
        val studentId = repository.getSession()?.selectedStudentId
        val timerActive = prefs.liveLessonTimerEnabled && prefs.notificationsEnabled
        if (studentId == null || (!timerActive && !hasLessonWidgets(context))) {
            alarmManager.cancel(pendingIntent)
            return
        }
        val today = AppClock.today.value
        val now = AppClock.nowTime.value
        val lessons = repository.getLessonsForDate(studentId, today)
            .filter { !it.isCancelled }
            .sortedBy { it.number }

        val boundaries = buildList {
            lessons.forEach { lesson ->
                lesson.startTime?.let { add(it) }
                lesson.endTime?.let { add(it) }
            }
        }.filter { it.isAfter(now) }.sorted()

        val midnightBoundary = LocalDateTime.of(today.plusDays(1), LocalTime.of(0, 0, 5))
        val nextTriggerDateTime = if (boundaries.isNotEmpty()) {
            LocalDateTime.of(today, boundaries.first()).plusSeconds(2)
        } else {
            midnightBoundary
        }
        val triggerMillis = nextTriggerDateTime
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        }
    }

    private fun hasLessonWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return listOf(
            DayScheduleWidgetReceiver::class.java,
            NextLessonWidgetReceiver::class.java,
            LessonCountdownWidgetReceiver::class.java,
        ).any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }

    suspend fun refreshTimerIfNeeded(context: Context, notificationHelper: NotificationHelper) {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.liveLessonTimerEnabled || !prefs.notificationsEnabled) {
            notificationHelper.cancelLessonTimerNotification()
            return
        }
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
    }
}

class LessonAlarmReceiver : BroadcastReceiver(), KoinComponent {
    private val notificationHelper: NotificationHelper by inject()

    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WidgetUpdater.refreshAll(context.applicationContext)
                LessonAlarmScheduler.refreshTimerIfNeeded(context.applicationContext, notificationHelper)
                LessonAlarmScheduler.scheduleNext(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Напоминания к личным заметкам уроков через AlarmManager.
 */
object LessonNoteReminderScheduler {
    fun schedule(context: Context, lessonId: String, text: String, triggerAtMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (triggerAtMillis <= System.currentTimeMillis()) {
            cancel(context, lessonId)
            return
        }
        val intent = reminderIntent(context, lessonId).apply {
            putExtra(EXTRA_LESSON_ID, lessonId)
            putExtra(EXTRA_NOTE_TEXT, text)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            6000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    fun cancel(context: Context, lessonId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = reminderIntent(context, lessonId)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            6000,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun reminderIntent(context: Context, lessonId: String) =
        Intent(context, LessonNoteReminderReceiver::class.java).apply {
            data = android.net.Uri.Builder().scheme("granit").authority("reminder").appendPath(lessonId).build()
        }

    const val EXTRA_LESSON_ID = "extra_lesson_id"
    const val EXTRA_NOTE_TEXT = "extra_note_text"
}

class LessonNoteReminderReceiver : BroadcastReceiver(), KoinComponent {
    private val repository: DiaryRepository by inject()
    private val preferencesStore: UserPreferencesStore by inject()
    private val notificationHelper: NotificationHelper by inject()

    override fun onReceive(context: Context, intent: Intent?) {
        val lessonId = intent?.getStringExtra(LessonNoteReminderScheduler.EXTRA_LESSON_ID) ?: return
        val text = intent.getStringExtra(LessonNoteReminderScheduler.EXTRA_NOTE_TEXT).orEmpty()
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val studentId = repository.getSession()?.selectedStudentId ?: return@launch
                val prefs = preferencesStore.getPreferences()
                if (!prefs.notificationsEnabled) return@launch
                val postponed = QuietHoursChecker.nextAllowedTime(repository, prefs, studentId, LocalDateTime.now())
                if (postponed == null) {
                    notificationHelper.showLessonNoteReminder(lessonId, text)
                } else {
                    val triggerAtMillis = postponed
                        .atZone(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                    LessonNoteReminderScheduler.schedule(context, lessonId, text, triggerAtMillis)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class BootCompletedReceiver : BroadcastReceiver(), KoinComponent {
    private val repository: DiaryRepository by inject()
    private val preferencesStore: UserPreferencesStore by inject()

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val isBootOrUpdate = action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED
        val isTimeOrZoneChanged = action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED
        val isWidgetRefreshEvent = action == Intent.ACTION_DATE_CHANGED || isTimeOrZoneChanged
        if (!isBootOrUpdate && !isWidgetRefreshEvent) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WidgetUpdater.refreshAll(context.applicationContext)
                LessonAlarmScheduler.scheduleNext(context.applicationContext)
                if (isBootOrUpdate || isTimeOrZoneChanged) {
                    val prefs = preferencesStore.getPreferences()
                    if (isBootOrUpdate) {
                        SyncScheduler.schedule(context, prefs.notificationsEnabled, prefs.syncIntervalMinutes)
                    }
                    EveningDigestScheduler.schedule(
                        context,
                        prefs.notificationsEnabled && prefs.eveningDigestEnabled,
                        prefs.eveningDigestMinutes,
                    )
                    val now = System.currentTimeMillis()
                    repository.getNotesWithReminders()
                        .forEach { note ->
                            val triggerAt = note.reminderAtEpochMillis ?: return@forEach
                            if (triggerAt > now) {
                                LessonNoteReminderScheduler.schedule(
                                    context = context,
                                    lessonId = note.lessonId,
                                    text = note.text,
                                    triggerAtMillis = triggerAt,
                                )
                            }
                        }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
