package ru.granit.diary.sync

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ru.granit.diary.widget.NextLessonSnapshot

/**
 * Выделенный хелпер для Live Updates / прогресс-уведомлений (таймер текущего урока и Помодоро).
 */
internal class LiveTimerNotifier(
    private val context: Context,
    private val ensureChannels: () -> Unit,
    private val canPostNotifications: () -> Boolean,
    private val tabPendingIntent: (requestCode: Int, tab: String) -> PendingIntent,
    private val safeNotify: (id: Int, notification: Notification) -> Unit,
) {
    fun canPostPromotedNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val method = manager.javaClass.getMethod("canPostPromotedNotifications")
            method.invoke(manager) as? Boolean ?: false
        } catch (_: ReflectiveOperationException) {
            false
        }
    }

    fun updateLessonTimerNotification(
        snapshot: NextLessonSnapshot,
        progressPercent: Int?,
        accentColorArgb: Int,
    ) {
        if (!canPostNotifications()) return
        ensureChannels()
        val builder = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_LESSON_TIMER_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(snapshot.title)
            .setContentText(listOf(snapshot.subtitle, snapshot.statusText).filter { it.isNotBlank() }.joinToString(" · "))
            .setColor(accentColorArgb)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(tabPendingIntent(NotificationHelper.NOTIFICATION_ID_LESSON_TIMER, NotificationHelper.TAB_DIARY))

        if (progressPercent != null) {
            applyLiveProgressStyle(builder, progressPercent, accentColorArgb)
        }
        safeNotify(NotificationHelper.NOTIFICATION_ID_LESSON_TIMER, builder.build())
    }

    fun updatePomodoroNotification(
        subjectName: String,
        remainingText: String,
        progressPercent: Int,
        accentColorArgb: Int,
    ) {
        if (!canPostNotifications()) return
        ensureChannels()
        val builder = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_LESSON_TIMER_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Помодоро · $subjectName")
            .setContentText("Осталось $remainingText")
            .setColor(accentColorArgb)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(tabPendingIntent(NotificationHelper.NOTIFICATION_ID_POMODORO, NotificationHelper.TAB_HOMEWORK))
        applyLiveProgressStyle(builder, progressPercent, accentColorArgb)
        safeNotify(NotificationHelper.NOTIFICATION_ID_POMODORO, builder.build())
    }

    fun cancelLessonTimerNotification() {
        NotificationManagerCompat.from(context).cancel(NotificationHelper.NOTIFICATION_ID_LESSON_TIMER)
    }

    fun cancelPomodoroNotification() {
        NotificationManagerCompat.from(context).cancel(NotificationHelper.NOTIFICATION_ID_POMODORO)
    }

    private fun applyLiveProgressStyle(
        builder: NotificationCompat.Builder,
        progressPercent: Int,
        accentColorArgb: Int,
    ) {
        val safeProgress = progressPercent.coerceIn(0, 100)
        if (Build.VERSION.SDK_INT >= 36) {
            val style = NotificationCompat.ProgressStyle()
                .setStyledByProgress(true)
                .setProgress(safeProgress)
            if (safeProgress > 0) {
                style.addProgressSegment(
                    NotificationCompat.ProgressStyle.Segment(safeProgress)
                        .setColor(accentColorArgb),
                )
            }
            if (safeProgress < 100) {
                style.addProgressSegment(
                    NotificationCompat.ProgressStyle.Segment(100 - safeProgress)
                        .setColor(0xFFE2E8F0.toInt()),
                )
            }
            builder.setStyle(style)
            try {
                val method = builder.javaClass.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
                method.invoke(builder, true)
            } catch (_: ReflectiveOperationException) {
            }
        } else {
            builder.setProgress(100, safeProgress, false)
        }
    }
}
