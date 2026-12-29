package ru.granit.diary.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ru.granit.diary.MainActivity
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.data.ScheduleChange
import ru.granit.diary.widget.NextLessonSnapshot

class NotificationHelper(private val context: Context) {

    fun ensureChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channels = listOf(
            NotificationChannel(CHANNEL_GRADES_ID, context.getString(R.string.notification_channel_grades), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.notification_channel_grades_desc)
            },
            NotificationChannel(CHANNEL_REMARKS_ID, context.getString(R.string.notification_channel_remarks), NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CHANNEL_HOMEWORK_ID, context.getString(R.string.notification_channel_homework), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_SCHEDULE_ID, context.getString(R.string.notification_channel_schedule), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_DIGEST_ID, context.getString(R.string.notification_channel_digest), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_NOTE_REMINDER_ID, context.getString(R.string.notification_channel_reminders), NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CHANNEL_LESSON_TIMER_ID, context.getString(R.string.notification_channel_timer), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            },
        )
        channels.forEach { manager.createNotificationChannel(it) }
    }

    fun showNewGradesNotification(grades: List<Grade>) {
        if (grades.isEmpty() || !canPostNotifications()) return
        ensureChannels()

        val bySubject = grades.groupBy { it.subjectId }
        val mgr = NotificationManagerCompat.from(context)
        bySubject.forEach { (subjectId, subjectGrades) ->
            val subjectName = subjectGrades.first().subjectName
            val groupKey = "granit_group_grades"
            val notifId = 1100 + (subjectId.hashCode() and 0x0FFF)
            val openSubject = subjectPendingIntent(notifId, subjectId, subjectName)
            val text = if (subjectGrades.size == 1) {
                val g = subjectGrades.first()
                buildString {
                    append(g.rawValue)
                    g.workType?.let { append(" · $it") }
                    g.comment?.let { append(" ($it)") }
                }
            } else {
                subjectGrades.joinToString(", ") { it.rawValue }
            }
            val n = NotificationCompat.Builder(context, CHANNEL_GRADES_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(context.getString(R.string.notification_new_grade_title, subjectName))
                .setContentText(text)
                .setAutoCancel(true)
                .setGroup(groupKey)
                .setContentIntent(openSubject)
                .addAction(0, context.getString(R.string.notification_open_subject), openSubject)
                .build()
            mgr.notify(notifId, n)
        }

        if (bySubject.size > 1) {
            val summary = NotificationCompat.Builder(context, CHANNEL_GRADES_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(context.getString(R.string.notification_new_grades_summary, grades.size))
                .setContentText(grades.take(4).joinToString(", ") { "${it.subjectName}: ${it.rawValue}" })
                .setGroup("granit_group_grades")
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setContentIntent(tabPendingIntent(NOTIFICATION_ID_GRADES, TAB_GRADES))
                .build()
            mgr.notify(NOTIFICATION_ID_GRADES, summary)
        }
    }

    fun showRemarksNotification(remarks: List<Grade>) {
        if (remarks.isEmpty() || !canPostNotifications()) return
        ensureChannels()
        val mgr = NotificationManagerCompat.from(context)
        remarks.groupBy { it.subjectId }.forEach { (subjectId, list) ->
            val subjectName = list.first().subjectName
            val notifId = 2100 + (subjectId.hashCode() and 0x0FFF)
            val openSubject = subjectPendingIntent(notifId, subjectId, subjectName)
            val detail = list.first().comment ?: "Новое замечание учителя"
            val n = NotificationCompat.Builder(context, CHANNEL_REMARKS_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Замечание: $subjectName")
                .setContentText(detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setGroup("granit_group_remarks")
                .setContentIntent(openSubject)
                .addAction(0, context.getString(R.string.notification_open_subject), openSubject)
                .build()
            mgr.notify(notifId, n)
        }
    }

    fun showNewHomeworkNotification(items: List<Homework>) {
        if (items.isEmpty() || !canPostNotifications()) return
        ensureChannels()
        val mgr = NotificationManagerCompat.from(context)
        val openHw = tabPendingIntent(NOTIFICATION_ID_HOMEWORK, TAB_HOMEWORK)
        if (items.size == 1) {
            val hw = items.first()
            val openSubject = subjectPendingIntent(NOTIFICATION_ID_HOMEWORK + 1, hw.subjectId, hw.subjectName)
            val markDoneIntent = Intent(context, HomeworkNotificationActionReceiver::class.java).apply {
                putExtra(HomeworkNotificationActionReceiver.EXTRA_HOMEWORK_ID, hw.id)
                putExtra(HomeworkNotificationActionReceiver.EXTRA_NOTIFICATION_ID, NOTIFICATION_ID_HOMEWORK)
            }
            val markDonePending = PendingIntent.getBroadcast(
                context,
                NOTIFICATION_ID_HOMEWORK + 10,
                markDoneIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, CHANNEL_HOMEWORK_ID)
                .setSmallIcon(android.R.drawable.ic_menu_agenda)
                .setContentTitle("Новое ДЗ: ${hw.subjectName}")
                .setContentText(hw.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(hw.text))
                .setAutoCancel(true)
                .setContentIntent(openHw)
                .addAction(0, context.getString(R.string.notification_open_subject), openSubject)
                .addAction(0, context.getString(R.string.action_done), markDonePending)
                .build()
            mgr.notify(NOTIFICATION_ID_HOMEWORK, n)
        } else {
            val inbox = NotificationCompat.InboxStyle()
            items.take(5).forEach { inbox.addLine("${it.subjectName}: ${it.text.take(60)}") }
            val n = NotificationCompat.Builder(context, CHANNEL_HOMEWORK_ID)
                .setSmallIcon(android.R.drawable.ic_menu_agenda)
                .setContentTitle("Новых заданий: ${items.size}")
                .setContentText(items.take(3).joinToString(", ") { it.subjectName })
                .setStyle(inbox)
                .setAutoCancel(true)
                .setContentIntent(openHw)
                .build()
            mgr.notify(NOTIFICATION_ID_HOMEWORK, n)
        }
    }

    fun showScheduleChangesNotification(changes: List<ScheduleChange>) {
        if (changes.isEmpty() || !canPostNotifications()) return
        ensureChannels()
        val mgr = NotificationManagerCompat.from(context)
        val openDiary = tabPendingIntent(NOTIFICATION_ID_SCHEDULE, TAB_DIARY)
        val inbox = NotificationCompat.InboxStyle()
        changes.take(5).forEach { inbox.addLine(it.description) }
        val first = changes.first()
        val builder = NotificationCompat.Builder(context, CHANNEL_SCHEDULE_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle(if (changes.size == 1) "Изменение в расписании" else "Изменения в расписании (${changes.size})")
            .setContentText(first.description)
            .setStyle(inbox)
            .setAutoCancel(true)
            .setContentIntent(openDiary)
        if (changes.size == 1) {
            builder.addAction(
                0,
                context.getString(R.string.notification_open_subject),
                subjectPendingIntent(NOTIFICATION_ID_SCHEDULE + 1, first.subjectId, first.subjectName),
            )
        }
        mgr.notify(NOTIFICATION_ID_SCHEDULE, builder.build())
    }

    fun showEveningDigestNotification(
        lessonsCount: Int,
        undoneHomeworkCount: Int,
        dayLabel: String,
    ) {
        if (!canPostNotifications()) return
        ensureChannels()
        val text = buildString {
            append("$dayLabel: ${RussianPlural.lessons(lessonsCount)}")
            if (undoneHomeworkCount > 0) {
                append(", не сделано ${RussianPlural.homeworks(undoneHomeworkCount)}")
            } else {
                append(", все задания выполнены")
            }
        }
        val n = NotificationCompat.Builder(context, CHANNEL_DIGEST_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle("Вечерняя сводка «Гранита»")
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(tabPendingIntent(NOTIFICATION_ID_DIGEST, TAB_HOMEWORK))
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_DIGEST, n)
    }

    fun showLessonNoteReminder(lessonId: String, text: String) {
        if (!canPostNotifications()) return
        ensureChannels()
        val notifId = 4100 + (lessonId.hashCode() and 0x0FFF)
        val n = NotificationCompat.Builder(context, CHANNEL_NOTE_REMINDER_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Напоминание к уроку")
            .setContentText(text.ifBlank { "Проверьте заметку в дневнике" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tabPendingIntent(notifId, TAB_DIARY))
            .build()
        NotificationManagerCompat.from(context).notify(notifId, n)
    }

    fun updateLessonTimerNotification(
        snapshot: NextLessonSnapshot,
        progressPercent: Int?,
    ) {
        if (!canPostNotifications()) return
        ensureChannels()
        val builder = NotificationCompat.Builder(context, CHANNEL_LESSON_TIMER_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(snapshot.title)
            .setContentText(listOf(snapshot.subtitle, snapshot.statusText).filter { it.isNotBlank() }.joinToString(" · "))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(tabPendingIntent(NOTIFICATION_ID_LESSON_TIMER, TAB_DIARY))

        if (progressPercent != null) {
            val safeProgress = progressPercent.coerceIn(0, 100)
            if (Build.VERSION.SDK_INT >= 36) {
                val style = NotificationCompat.ProgressStyle()
                    .setStyledByProgress(true)
                    .setProgress(safeProgress)
                if (safeProgress > 0) {
                    style.addProgressSegment(
                        NotificationCompat.ProgressStyle.Segment(safeProgress)
                            .setColor(0xFF2563EB.toInt()),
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
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_LESSON_TIMER, builder.build())
    }

    fun cancelLessonTimerNotification() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_LESSON_TIMER)
    }

    private fun tabPendingIntent(requestCode: Int, tab: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, tab)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun subjectPendingIntent(
        requestCode: Int,
        subjectId: String,
        subjectName: String,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_SUBJECT_ID, subjectId)
            putExtra(EXTRA_OPEN_SUBJECT_NAME, subjectName)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    companion object {
        const val CHANNEL_GRADES_ID = "granit_new_grades"
        const val CHANNEL_REMARKS_ID = "granit_remarks"
        const val CHANNEL_HOMEWORK_ID = "granit_homework"
        const val CHANNEL_SCHEDULE_ID = "granit_schedule"
        const val CHANNEL_DIGEST_ID = "granit_evening_digest"
        const val CHANNEL_NOTE_REMINDER_ID = "granit_note_reminders"
        const val CHANNEL_LESSON_TIMER_ID = "granit_lesson_timer"

        const val NOTIFICATION_ID_GRADES = 1001
        const val NOTIFICATION_ID_HOMEWORK = 1002
        const val NOTIFICATION_ID_SCHEDULE = 1003
        const val NOTIFICATION_ID_DIGEST = 1004
        const val NOTIFICATION_ID_LESSON_TIMER = 1005

        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_SUBJECT_ID = "extra_open_subject_id"
        const val EXTRA_OPEN_SUBJECT_NAME = "extra_open_subject_name"
        const val TAB_DIARY = "diary"
        const val TAB_GRADES = "grades"
        const val TAB_HOMEWORK = "homework"
    }
}
