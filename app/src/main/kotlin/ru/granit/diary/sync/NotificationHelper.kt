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
import ru.granit.diary.core.model.entity.Grade

class NotificationHelper(private val context: Context) {

    fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_GRADES_ID,
            context.getString(R.string.notification_channel_grades),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_grades_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun showNewGradesNotification(grades: List<Grade>) {
        if (grades.isEmpty()) return
        if (!canPostNotifications()) return

        ensureChannel()

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, TAB_GRADES)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_GRADES,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_GRADES_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (grades.size == 1) {
            val grade = grades.first()
            val detail = buildString {
                append(grade.rawValue)
                grade.workType?.let { append(" · $it") }
                grade.comment?.let { append(" ($it)") }
            }
            builder
                .setContentTitle(context.getString(R.string.notification_new_grade_title, grade.subjectName))
                .setContentText(detail)
        } else {
            val inbox = NotificationCompat.InboxStyle()
            grades.take(5).forEach { g ->
                inbox.addLine("${g.subjectName}: ${g.rawValue}")
            }
            builder
                .setContentTitle(context.getString(R.string.notification_new_grades_summary, grades.size))
                .setContentText(grades.take(3).joinToString(", ") { "${it.subjectName}: ${it.rawValue}" })
                .setStyle(inbox)
        }

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_GRADES, builder.build())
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
        const val NOTIFICATION_ID_GRADES = 1001
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val TAB_DIARY = "diary"
        const val TAB_GRADES = "grades"
    }
}
